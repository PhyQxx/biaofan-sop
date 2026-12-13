package com.biaofan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.entity.*;
import com.biaofan.mapper.*;
import com.biaofan.service.GamificationService;
import com.biaofan.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 积分化服务实现类
 * 提供用户等级、经验值、积分、排行榜、徽章、商城兑换等功能
 * 动态加载 gamification_growth_rules 表中的规则
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GamificationServiceImpl implements GamificationService {

    private final GamificationUserStatsMapper statsMapper;
    private final GamificationBadgeDefinitionMapper badgeDefMapper;
    private final GamificationUserBadgeMapper userBadgeMapper;
    private final GamificationScoreHistoryMapper scoreHistoryMapper;
    private final GamificationStoreProductMapper storeProductMapper;
    private final GamificationUserProductMapper userProductMapper;
    private final GamificationGrowthRuleMapper ruleMapper;
    private final UserMapper userMapper;
    private final OrganizationMapper organizationMapper;
    private final SopExecutionMapper executionMapper;
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    // === 徽章条件 ===

    /** 内置徽章的默认条件：后台没有填写可解析的条件时使用 */
    private static final Map<String, String> BUILTIN_BADGE_RULES = Map.of(
            "beginner", "completed_count>=1",
            "process_expert", "completed_count>=50",
            "streak_lover", "streak_days>=7");

    /**
     * 徽章条件的写法：指标 运算符 数值，如 completed_count>=10、streak_days>=7、level>=5、score>=500。
     * 不是这种写法的条件（如纯文字说明）不会被自动判断，只能人工颁发。
     */
    private static final Pattern BADGE_RULE_PATTERN = Pattern.compile(
            "^\\s*(completed_count|streak_days|level|score|badge_count)\\s*(>=|>|==|=)\\s*(\\d+)\\s*$");

    // === 动态规则获取 (带缓存) ===

    private JsonNode getRuleConfig(String type, String key) {
        GamificationGrowthRule rule = ruleMapper.selectOne(new LambdaQueryWrapper<GamificationGrowthRule>()
                .eq(GamificationGrowthRule::getRuleType, type)
                .eq(GamificationGrowthRule::getRuleKey, key)
                .eq(GamificationGrowthRule::getIsActive, true));
        if (rule == null || rule.getRuleValue() == null) return null;
        try {
            return objectMapper.readTree(rule.getRuleValue());
        } catch (Exception e) {
            log.error("[Gamification] 解析规则失败 type={}, key={}", type, key, e);
            return null;
        }
    }

    private int getExpNeededForNextLevel(int currentLevel) {
        // 从 L1, L2... 规则中获取
        JsonNode config = getRuleConfig("level_exp", "L" + currentLevel);
        if (config != null && config.has("exp_to_next")) {
            return config.get("exp_to_next").asInt();
        }
        return currentLevel * 100; // 兜底
    }

    private String calculateRank(int level, int currentExp) {
        // 从 segment_threshold 中获取
        List<GamificationGrowthRule> segments = ruleMapper.selectList(new LambdaQueryWrapper<GamificationGrowthRule>()
                .eq(GamificationGrowthRule::getRuleType, "segment_threshold")
                .eq(GamificationGrowthRule::getIsActive, true));
        
        String bestRank = "bronze";
        int maxMinExp = -1;

        for (GamificationGrowthRule rule : segments) {
            try {
                JsonNode node = objectMapper.readTree(rule.getRuleValue());
                int minExp = node.get("min_exp").asInt();
                // 注意：这里由于等级系统可能重置经验，计算段位时通常用总经验或当前等级综合判断
                // 这里暂时简化为：如果当前等级规则的 total_exp 加上当前 exp 超过阈值
                if (currentExp >= minExp && minExp > maxMinExp) {
                    maxMinExp = minExp;
                    bestRank = rule.getRuleKey();
                }
            } catch (Exception ignored) {}
        }
        return bestRank;
    }

    // === Rank Display ===
    
    private String rankName(String r) {
        return switch (r) { 
            case "king" -> "王者"; 
            case "diamond" -> "钻石"; 
            case "gold" -> "黄金"; 
            case "silver" -> "白银"; 
            default -> "青铜"; 
        };
    }
    
    private String rankIcon(String r) {
        return switch (r) { 
            case "king" -> "👑"; 
            case "diamond" -> "💎"; 
            case "gold" -> "🥇"; 
            case "silver" -> "🥈"; 
            default -> "🥉"; 
        };
    }

    static int activeStreak(LocalDateTime last, Integer days, LocalDate today) {
        if (last == null || days == null || last.toLocalDate().isBefore(today.minusDays(1))) return 0;
        return days;
    }

    private Map<String, Object> buildStats(GamificationUserStats s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userId", s.getUserId());
        m.put("level", s.getLevel());
        m.put("exp", s.getExp());
        m.put("totalScore", s.getTotalScore());
        m.put("rank", s.getRank());
        m.put("rankName", rankName(s.getRank()));
        m.put("rankIcon", rankIcon(s.getRank()));
        m.put("streakDays", activeStreak(s.getLastActiveAt(), s.getStreakDays(), LocalDate.now()));
        m.put("lastActiveAt", s.getLastActiveAt());
        
        int next = getExpNeededForNextLevel(s.getLevel());
        m.put("expToNext", next);
        m.put("expProgress", next > 0 ? Math.round((double) s.getExp() / next * 100) : 0);
        return m;
    }

    @Override
    @Cacheable(value = "gamificationProfile", key = "#userId + '_' + (#orgId != null ? #orgId : '0')")
    public Map<String, Object> getProfile(Long userId, Long orgId) {
        GamificationUserStats s = getOrCreateStats(userId, orgId);
        Map<String, Object> p = buildStats(s);

        List<Map<String, Object>> badges = getBadges(userId);
        p.put("badges", badges);
        p.put("totalBadges", badges.size());
        p.put("unlockedBadges", badges.stream().filter(b -> (boolean)b.get("unlocked")).count());

        List<Map<String, Object>> hist = getScoreHistory(userId, orgId, 1, 5);
        p.put("recentHistory", hist);

        return p;
    }

    @Override
    public List<Map<String, Object>> getBadges(Long userId) {
        List<GamificationBadgeDefinition> all = badgeDefMapper.selectList(null);
        List<GamificationUserBadge> unlockedBadges = userBadgeMapper.selectList(
            new LambdaQueryWrapper<GamificationUserBadge>().eq(GamificationUserBadge::getUserId, userId));
        Set<Long> unlockedIds = new HashSet<>();
        unlockedBadges.forEach(b -> unlockedIds.add(b.getBadgeId()));

        List<Map<String, Object>> result = new ArrayList<>();
        for (GamificationBadgeDefinition def : all) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", def.getId());
            m.put("badgeKey", def.getBadgeKey());
            m.put("name", def.getName());
            m.put("icon", def.getIcon());
            m.put("rarity", def.getRarity());
            m.put("description", def.getDescription());
            m.put("unlocked", unlockedIds.contains(def.getId()));
            result.add(m);
        }
        return result;
    }

    @Override
    public Map<String, Object> getBadgeDetail(Long userId, Long badgeId) {
        GamificationBadgeDefinition def = badgeDefMapper.selectById(badgeId);
        if (def == null) return Map.of("error", "Badge not found");
        boolean unlocked = userBadgeMapper.selectCount(
            new LambdaQueryWrapper<GamificationUserBadge>()
                .eq(GamificationUserBadge::getUserId, userId)
                .eq(GamificationUserBadge::getBadgeId, badgeId)) > 0;

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", def.getId()); m.put("badgeKey", def.getBadgeKey());
        m.put("name", def.getName()); m.put("icon", def.getIcon());
        m.put("rarity", def.getRarity()); m.put("description", def.getDescription());
        m.put("unlocked", unlocked);
        return m;
    }

    @Override
    public List<Map<String, Object>> getLeaderboard(String period, Long orgId) {
        LocalDate today = LocalDate.now();
        // 日榜 / 周榜 / 月榜统计周期内新获得的积分；总榜按累计积分
        LocalDateTime since = null;
        if ("day".equals(period)) {
            since = today.atStartOfDay();
        } else if ("week".equals(period) || "weekly".equals(period)) {
            since = today.with(DayOfWeek.MONDAY).atStartOfDay();
        } else if ("month".equals(period) || "monthly".equals(period)) {
            since = today.withDayOfMonth(1).atStartOfDay();
        }

        // userId → 周期内积分（总榜为累计积分）
        Map<Long, Long> scores = new LinkedHashMap<>();
        if (since == null) {
            LambdaQueryWrapper<GamificationUserStats> q = new LambdaQueryWrapper<GamificationUserStats>()
                    .orderByDesc(GamificationUserStats::getTotalScore)
                    .last("LIMIT 20");
            if (orgId == null) {
                q.isNull(GamificationUserStats::getOrgId);
            } else {
                q.eq(GamificationUserStats::getOrgId, orgId);
            }
            for (GamificationUserStats s : statsMapper.selectList(q)) {
                scores.put(s.getUserId(), s.getTotalScore() != null ? s.getTotalScore().longValue() : 0L);
            }
        } else {
            for (Map<String, Object> row : scoreHistoryMapper.sumEarnedByUserSince(since, orgId)) {
                scores.put(((Number) row.get("userId")).longValue(), ((Number) row.get("score")).longValue());
            }
        }
        if (scores.isEmpty()) return Collections.emptyList();

        Map<Long, User> userMap = userNames(scores.keySet());
        Map<Long, GamificationUserStats> statsMap = statsOf(scores.keySet(), orgId);

        List<Map<String, Object>> r = new ArrayList<>();
        int rankIdx = 1;
        for (Map.Entry<Long, Long> entry : scores.entrySet()) {
            GamificationUserStats s = statsMap.get(entry.getKey());
            int level = s != null && s.getLevel() != null ? s.getLevel() : 1;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("userId", entry.getKey());
            User user = userMap.get(entry.getKey());
            m.put("username", user != null ? user.getUsername() : "用户" + entry.getKey());
            m.put("score", entry.getValue());
            m.put("rank", rankIdx++);
            m.put("level", level);
            m.put("rankTitle", rankName(s != null ? s.getRank() : "bronze"));
            r.add(m);
        }
        return r;
    }

    @Override
    public Map<String, Object> getLeaderboardOverview(Long orgId) {
        // 周榜、月榜、总榜各自取前三
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("weekly", getLeaderboard("week", orgId).stream().limit(3).toList());
        r.put("monthly", getLeaderboard("month", orgId).stream().limit(3).toList());
        r.put("all", getLeaderboard("all", orgId).stream().limit(3).toList());
        return r;
    }

    private Map<Long, User> userNames(Collection<Long> userIds) {
        if (userIds.isEmpty()) return Map.of();
        return userMapper.selectBatchIds(userIds).stream()
                .collect(java.util.stream.Collectors.toMap(User::getId, u -> u));
    }

    private Map<Long, GamificationUserStats> statsOf(Collection<Long> userIds, Long orgId) {
        if (userIds.isEmpty()) return Map.of();
        LambdaQueryWrapper<GamificationUserStats> q = new LambdaQueryWrapper<GamificationUserStats>()
                .in(GamificationUserStats::getUserId, userIds);
        if (orgId == null) {
            q.isNull(GamificationUserStats::getOrgId);
        } else {
            q.eq(GamificationUserStats::getOrgId, orgId);
        }
        return statsMapper.selectList(q).stream()
                .collect(java.util.stream.Collectors.toMap(GamificationUserStats::getUserId, s -> s, (a, b) -> a));
    }

    @Override
    public Map<String, Object> getScore(Long userId, Long orgId) {
        GamificationUserStats s = getOrCreateStats(userId, orgId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("balance", s.getAvailableScore());
        m.put("totalEarned", s.getTotalScore());
        m.put("totalSpent", s.getTotalScore() - s.getAvailableScore());
        return m;
    }

    @Override
    public List<Map<String, Object>> getScoreHistory(Long userId, Long orgId, int page, int size) {
        if (size > 100) size = 100;
        Page<GamificationScoreHistory> p = new Page<>(page, size);
        // 流水按所属空间区分：个人空间与各组织互不混在一起
        LambdaQueryWrapper<GamificationScoreHistory> q = new LambdaQueryWrapper<GamificationScoreHistory>()
                .eq(GamificationScoreHistory::getUserId, userId);
        if (orgId == null) {
            q.isNull(GamificationScoreHistory::getOrgId);
        } else {
            q.eq(GamificationScoreHistory::getOrgId, orgId);
        }
        List<GamificationScoreHistory> records = scoreHistoryMapper.selectPage(p, q.orderByDesc(GamificationScoreHistory::getCreatedAt)).getRecords();
        List<Map<String, Object>> r = new ArrayList<>();
        for (GamificationScoreHistory h : records) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", h.getId()); m.put("type", h.getType());
            m.put("amount", h.getAmount()); m.put("reason", h.getReason());
            m.put("createdAt", h.getCreatedAt());
            r.add(m);
        }
        return r;
    }

    @Override
    @Transactional
    @CacheEvict(value = "gamificationProfile", key = "#userId + '_' + (#orgId != null ? #orgId : '0')")
    public Map<String, Object> redeemProduct(Long userId, Long orgId, Long productId) {
        GamificationStoreProduct product = storeProductMapper.selectById(productId);
        if (product == null || !Boolean.TRUE.equals(product.getActive())) throw new RuntimeException("商品不存在或已下架");

        GamificationUserStats s = getOrCreateStats(userId, orgId);
        int price = product.getPrice() != null ? product.getPrice() : 0;
        // 原子扣减：余额不足或并发兑换时都不会把积分扣成负数
        if (price > 0 && statsMapper.deductScoreById(s.getId(), price) == 0) {
            throw new RuntimeException("积分不足");
        }
        // 有库存数量的商品需要原子扣库存；库存为空表示不限量
        if (product.getStock() != null && storeProductMapper.deductStock(productId) == 0) {
            if (price > 0) {
                statsMapper.addScoreExp(s.getId(), 0, price);
            }
            throw new RuntimeException("该商品已兑完");
        }
        s = statsMapper.selectById(s.getId());

        GamificationScoreHistory h = new GamificationScoreHistory();
        h.setUserId(userId); h.setOrgId(orgId); h.setType("redeem"); h.setAmount(-price);
        h.setReason("兑换商品: " + product.getName());
        h.setCreatedAt(LocalDateTime.now());
        scoreHistoryMapper.insert(h);

        GamificationUserProduct up = new GamificationUserProduct();
        up.setUserId(userId); up.setProductId(productId); up.setEquipped(false);
        up.setRedeemedAt(LocalDateTime.now());
        userProductMapper.insert(up);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("productId", productId); r.put("productName", product.getName());
        r.put("remainingScore", s.getAvailableScore());
        return r;
    }

    @Override
    public Map<String, Object> getStore(int page, int size) {
        Page<GamificationStoreProduct> p = new Page<>(page, size);
        Page<GamificationStoreProduct> resultPage = storeProductMapper.selectPage(p,
            new LambdaQueryWrapper<GamificationStoreProduct>()
                .eq(GamificationStoreProduct::getActive, true)
                .orderByAsc(GamificationStoreProduct::getPrice));
        List<Map<String, Object>> r = new ArrayList<>();
        for (GamificationStoreProduct prod : resultPage.getRecords()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", prod.getId()); m.put("name", prod.getName()); m.put("icon", prod.getIcon());
            m.put("description", prod.getDescription()); m.put("price", prod.getPrice());
            m.put("stock", prod.getStock()); m.put("active", prod.getActive());
            r.add(m);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("records", r);
        result.put("total", resultPage.getTotal());
        return result;
    }

    @Override
    public Map<String, Object> getProgress(Long userId, Long orgId) {
        GamificationUserStats s = getOrCreateStats(userId, orgId);
        return buildStats(s);
    }

    @Override
    public List<Map<String, Object>> getLevelRanking(Long orgId) {
        LambdaQueryWrapper<GamificationUserStats> q = new LambdaQueryWrapper<GamificationUserStats>()
                .orderByDesc(GamificationUserStats::getLevel)
                .orderByDesc(GamificationUserStats::getExp)
                .last("LIMIT 10");
        if (orgId != null) q.eq(GamificationUserStats::getOrgId, orgId);
        else q.isNull(GamificationUserStats::getOrgId);
        
        List<GamificationUserStats> top = statsMapper.selectList(q);
        List<Map<String, Object>> r = new ArrayList<>();
        for (GamificationUserStats s : top) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("userId", s.getUserId()); m.put("level", s.getLevel());
            r.add(m);
        }
        return r;
    }

    @Override
    public List<Map<String, Object>> getTeamLeaderboard(Long rootOrgId) {
        Organization root = organizationMapper.selectById(rootOrgId);
        if (root == null) return Collections.emptyList();

        // 1. 获取所有子组织
        List<Organization> orgs = organizationMapper.selectList(new LambdaQueryWrapper<Organization>()
                .likeRight(Organization::getPath, root.getPath()));
        
        if (orgs.isEmpty()) return Collections.emptyList();

        // 2. 聚合每个组织的积分
        List<Map<String, Object>> results = new ArrayList<>();
        for (Organization org : orgs) {
            // 查询该组织下所有成员的积分总和
            List<GamificationUserStats> statsList = statsMapper.selectList(
                new LambdaQueryWrapper<GamificationUserStats>().eq(GamificationUserStats::getOrgId, org.getId())
            );
            int teamScore = statsList.stream().mapToInt(GamificationUserStats::getTotalScore).sum();
            
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("orgId", org.getId());
            m.put("orgName", org.getName());
            m.put("score", teamScore);
            results.add(m);
        }

        // 3. 排序
        results.sort((a, b) -> ((Integer) b.get("score")).compareTo((Integer) a.get("score")));
        
        return results;
    }

    @Override
    @Transactional
    @CacheEvict(value = "gamificationProfile", key = "#userId + '_' + (#orgId != null ? #orgId : '0')")
    public void onExecutionCompleted(Long userId, Long orgId, Long sopId) {
        if (userId == null) return;
        log.info("[Gamification] 触发执行奖励 userId={}, orgId={}", userId, orgId);
        GamificationUserStats s = getOrCreateStats(userId, orgId);
        // 连续天数依赖"上一次活跃时间"，需要在刷新活跃时间之前计算
        int streakDays = nextStreak(s.getLastActiveAt(), s.getStreakDays(), LocalDate.now());

        // 获取奖励规则
        int addExp = 10;
        int addScore = 5;
        JsonNode rewardRule = getRuleConfig("score_rule", "basic_execution");
        if (rewardRule != null) {
            addExp = rewardRule.has("reward_exp") ? rewardRule.get("reward_exp").asInt() : addExp;
            addScore = rewardRule.has("reward_score") ? rewardRule.get("reward_score").asInt() : addScore;
        }

        // 原子累加，避免并发完成时读改写互相覆盖
        statsMapper.addScoreExp(s.getId(), addExp, addScore);
        s = statsMapper.selectById(s.getId());
        if (s == null) {
            log.warn("[Gamification] 积分账户 {} 不存在，跳过升级与勋章检查", userId);
            return;
        }

        // 升级逻辑：按规则逐级扣除所需经验
        int consumedExp = 0;
        int level = s.getLevel() != null ? s.getLevel() : 1;
        int exp = s.getExp() != null ? s.getExp() : 0;
        int needed = getExpNeededForNextLevel(level);
        while (exp >= needed && level < 100 && needed > 0) {
            exp -= needed;
            consumedExp += needed;
            level++;
            needed = getExpNeededForNextLevel(level);
        }

        // 更新段位 (根据当前等级主键 L1, L2... 对应的累计经验或直接等级划分)
        String rank = calculateRank(level, exp);
        statsMapper.applyLevelUp(s.getId(), consumedExp, level, rank, streakDays);
        s.setLevel(level);
        s.setExp(exp);
        s.setRank(rank);
        s.setStreakDays(streakDays);
        s.setTotalScore(s.getTotalScore() != null ? s.getTotalScore() + addScore : addScore);
        s.setAvailableScore(s.getAvailableScore() != null ? s.getAvailableScore() + addScore : addScore);

        // 记录历史
        GamificationScoreHistory h = new GamificationScoreHistory();
        h.setUserId(userId); h.setOrgId(orgId); h.setType("earn"); h.setAmount(addScore);
        h.setReason("完成 SOP 执行奖励"); h.setCreatedAt(LocalDateTime.now());
        scoreHistoryMapper.insert(h);

        grantBadges(userId, s);
    }

    /**
     * 下一次的连续执行天数：当天已有记录则不变，最近一次是昨天则加一，否则从 1 重新开始
     */
    static int nextStreak(LocalDateTime lastActiveAt, Integer currentStreak, LocalDate today) {
        int current = currentStreak == null ? 0 : currentStreak;
        if (lastActiveAt == null) return 1;
        LocalDate last = lastActiveAt.toLocalDate();
        if (last.equals(today)) return Math.max(1, current);
        if (last.equals(today.minusDays(1))) return current + 1;
        return 1;
    }

    /**
     * 按后台配置的条件检查并颁发勋章
     * <p>条件写成"指标 运算符 数值"的会被自动判断，支持的指标：
     * completed_count 累计完成次数、streak_days 连续天数、level 等级、score 累计积分、badge_count 已有徽章数。
     * 内置徽章在条件不可解析时使用默认条件。
     */
    private void grantBadges(Long userId, GamificationUserStats s) {
        List<GamificationBadgeDefinition> definitions = badgeDefMapper.selectList(null);
        if (definitions.isEmpty()) return;

        Long completedCount = executionMapper.selectCount(new LambdaQueryWrapper<SopExecution>()
                .eq(SopExecution::getExecutorId, userId)
                .eq(SopExecution::getStatus, "completed"));
        Map<String, Long> metrics = new HashMap<>();
        metrics.put("completed_count", completedCount != null ? completedCount : 0L);
        metrics.put("streak_days", s.getStreakDays() != null ? s.getStreakDays().longValue() : 0L);
        metrics.put("level", s.getLevel() != null ? s.getLevel().longValue() : 1L);
        metrics.put("score", s.getTotalScore() != null ? s.getTotalScore().longValue() : 0L);
        long badgeCount = userBadgeMapper.selectCount(new LambdaQueryWrapper<GamificationUserBadge>()
                .eq(GamificationUserBadge::getUserId, userId));
        metrics.put("badge_count", badgeCount);

        for (GamificationBadgeDefinition def : definitions) {
            boolean owned = userBadgeMapper.selectCount(new LambdaQueryWrapper<GamificationUserBadge>()
                    .eq(GamificationUserBadge::getUserId, userId)
                    .eq(GamificationUserBadge::getBadgeId, def.getId())) > 0;
            if (owned) continue;

            String expression = def.getCondition();
            boolean satisfied = isRuleSatisfied(expression, metrics);
            if (!satisfied && isRuleExpression(expression)) {
                // 条件是可判断的写法但未满足
                continue;
            }
            if (!satisfied) {
                // 条件是文字说明或为空：内置徽章按默认条件判断，其余只能人工颁发
                satisfied = isRuleSatisfied(BUILTIN_BADGE_RULES.get(def.getBadgeKey()), metrics);
                if (!satisfied) continue;
            }

            grantBadge(userId, def, s);
            metrics.put("badge_count", metrics.get("badge_count") + 1);
        }
    }

    /** 条件为空或无法解析时返回 false */
    private boolean isRuleSatisfied(String expression, Map<String, Long> metrics) {
        if (expression == null) return false;
        Matcher matcher = BADGE_RULE_PATTERN.matcher(expression);
        if (!matcher.matches()) return false;
        Long value = metrics.getOrDefault(matcher.group(1), 0L);
        long threshold = Long.parseLong(matcher.group(3));
        return switch (matcher.group(2)) {
            case ">" -> value > threshold;
            case "=", "==" -> value == threshold;
            default -> value >= threshold;
        };
    }

    /** 条件是否为可自动判断的写法 */
    private boolean isRuleExpression(String expression) {
        return expression != null && BADGE_RULE_PATTERN.matcher(expression).matches();
    }

    private void grantBadge(Long userId, GamificationBadgeDefinition def, GamificationUserStats s) {
        GamificationUserBadge ub = new GamificationUserBadge();
        ub.setUserId(userId); ub.setBadgeId(def.getId());
        ub.setUnlockedAt(LocalDateTime.now());
        userBadgeMapper.insert(ub);
        log.info("[Gamification] 授予勋章: userId={}, badge={}", userId, def.getName());

        // 奖励优先取徽章自身配置的数值，其次取规则表
        int rewardExp = def.getRewardExp() != null ? def.getRewardExp() : 0;
        int rewardScore = def.getRewardScore() != null ? def.getRewardScore() : 0;
        if (rewardExp == 0 && rewardScore == 0) {
            JsonNode badgeReward = getRuleConfig("score_rule", def.getBadgeKey());
            if (badgeReward != null) {
                rewardExp = badgeReward.has("reward_exp") ? badgeReward.get("reward_exp").asInt() : 0;
                rewardScore = badgeReward.has("reward_score") ? badgeReward.get("reward_score").asInt() : 0;
            }
        }
        if (rewardExp > 0 || rewardScore > 0) {
            statsMapper.addScoreExp(s.getId(), Math.max(0, rewardExp), Math.max(0, rewardScore));
        }

        notificationService.createAndDispatch(userId, "badge_unlocked", "获得新勋章",
                "恭喜！你获得了勋章「" + def.getName() + "」。", null, null);
    }

    private GamificationUserStats getOrCreateStats(Long userId, Long orgId) {
        LambdaQueryWrapper<GamificationUserStats> q = new LambdaQueryWrapper<GamificationUserStats>().eq(GamificationUserStats::getUserId, userId);
        if (orgId == null) q.isNull(GamificationUserStats::getOrgId);
        else q.eq(GamificationUserStats::getOrgId, orgId);
        
        GamificationUserStats s = statsMapper.selectOne(q);
        if (s == null) {
            s = new GamificationUserStats();
            s.setUserId(userId); s.setOrgId(orgId);
            s.setLevel(1); s.setExp(0); s.setTotalScore(0); s.setAvailableScore(0);
            s.setRank("bronze"); s.setStreakDays(0);
            s.setCreatedAt(LocalDateTime.now()); s.setUpdatedAt(LocalDateTime.now());
            statsMapper.insert(s);
        }
        return s;
    }

    @Override
    public Map<String, Object> season(Long userId, Long orgId) {
        LocalDate today = LocalDate.now();
        LocalDate first = today.withDayOfMonth(1);
        LocalDateTime start = first.atStartOfDay();
        LocalDateTime end = first.plusMonths(1).atStartOfDay();
        var query = new LambdaQueryWrapper<SopExecution>()
                .eq(SopExecution::getExecutorId, userId)
                .eq(SopExecution::getStatus, "completed")
                .ge(SopExecution::getCompletedAt, today.atStartOfDay())
                .lt(SopExecution::getCompletedAt, today.plusDays(1).atStartOfDay());
        if (orgId == null) query.isNull(SopExecution::getOrgId);
        else query.eq(SopExecution::getOrgId, orgId);
        long completed = executionMapper.selectCount(query);
        long earned = scoreHistoryMapper.earned(userId, orgId, start, end);
        return Map.of("month", java.time.YearMonth.from(today).toString(),
                "endsOn", first.plusMonths(1).minusDays(1).toString(),
                "completed", completed, "earned", earned, "title", seasonTitle(earned),
                "teams", orgId == null ? List.of() : scoreHistoryMapper.teamSeason(orgId, start, end));
    }

    static String seasonTitle(long earned) {
        if (earned >= 300) return "领航者";
        if (earned >= 100) return "远航者";
        return earned > 0 ? "启航者" : "等待启航";
    }
}
