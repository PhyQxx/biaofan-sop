package com.biaofan.service.impl;

import com.biaofan.MpTestSupport;
import com.biaofan.entity.GamificationGrowthRule;
import com.biaofan.entity.GamificationScoreHistory;
import com.biaofan.entity.GamificationStoreProduct;
import com.biaofan.entity.GamificationUserBadge;
import com.biaofan.entity.GamificationUserProduct;
import com.biaofan.entity.GamificationUserStats;
import com.biaofan.mapper.GamificationBadgeDefinitionMapper;
import com.biaofan.entity.GamificationBadgeDefinition;
import com.biaofan.entity.User;
import com.biaofan.mapper.GamificationGrowthRuleMapper;
import com.biaofan.mapper.GamificationScoreHistoryMapper;
import com.biaofan.mapper.GamificationStoreProductMapper;
import com.biaofan.mapper.GamificationUserBadgeMapper;
import com.biaofan.mapper.GamificationUserProductMapper;
import com.biaofan.mapper.GamificationUserStatsMapper;
import com.biaofan.mapper.OrganizationMapper;
import com.biaofan.mapper.SopExecutionMapper;
import com.biaofan.mapper.UserMapper;
import com.biaofan.service.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("游戏化：积分扣减与累加的原子性")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GamificationServiceImplTest {

    private static final long USER = 7L;
    private static final long STATS_ID = 9L;
    private static final long PRODUCT_ID = 21L;

    @Mock private GamificationUserStatsMapper statsMapper;
    @Mock private GamificationBadgeDefinitionMapper badgeDefMapper;
    @Mock private GamificationUserBadgeMapper userBadgeMapper;
    @Mock private GamificationScoreHistoryMapper scoreHistoryMapper;
    @Mock private GamificationStoreProductMapper storeProductMapper;
    @Mock private GamificationUserProductMapper userProductMapper;
    @Mock private GamificationGrowthRuleMapper ruleMapper;
    @Mock private UserMapper userMapper;
    @Mock private OrganizationMapper organizationMapper;
    @Mock private SopExecutionMapper executionMapper;
    @Mock private NotificationService notificationService;

    private GamificationServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        MpTestSupport.initTableInfo(GamificationUserStats.class, GamificationGrowthRule.class);
    }

    @BeforeEach
    void setUp() {
        service = new GamificationServiceImpl(statsMapper, badgeDefMapper, userBadgeMapper, scoreHistoryMapper,
                storeProductMapper, userProductMapper, ruleMapper, userMapper, organizationMapper, executionMapper,
                new ObjectMapper(), notificationService);
        when(statsMapper.selectOne(any())).thenReturn(stats(1, 0, 50));
        when(ruleMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(executionMapper.selectCount(any())).thenReturn(0L);
    }

    private GamificationUserStats stats(int level, int exp, int available) {
        GamificationUserStats s = new GamificationUserStats();
        s.setId(STATS_ID);
        s.setUserId(USER);
        s.setLevel(level);
        s.setExp(exp);
        s.setTotalScore(available);
        s.setAvailableScore(available);
        s.setStreakDays(0);
        return s;
    }

    private User user(long id, String name) {
        User u = new User();
        u.setId(id);
        u.setUsername(name);
        return u;
    }

    private GamificationStoreProduct product(int price) {
        GamificationStoreProduct product = new GamificationStoreProduct();
        product.setId(PRODUCT_ID);
        product.setName("下午茶");
        product.setPrice(price);
        product.setActive(true);
        return product;
    }

    @Test
    @DisplayName("兑换：原子扣减失败（余额不足）时抛出异常，不写流水也不发商品")
    void redeemFailsWhenDeductReturnsZero() {
        when(storeProductMapper.selectById(PRODUCT_ID)).thenReturn(product(100));
        when(statsMapper.deductScoreById(STATS_ID, 100)).thenReturn(0);

        RuntimeException e = assertThrows(RuntimeException.class, () -> service.redeemProduct(USER, null, PRODUCT_ID));

        assertEquals("积分不足", e.getMessage());
        verify(scoreHistoryMapper, never()).insert(any(GamificationScoreHistory.class));
        verify(userProductMapper, never()).insert(any(GamificationUserProduct.class));
        // 不再使用读改写方式扣分
        verify(statsMapper, never()).updateById(any(GamificationUserStats.class));
    }

    @Test
    @DisplayName("兑换：原子扣减成功后写入流水与兑换记录")
    void redeemWritesHistoryAndUserProduct() {
        when(storeProductMapper.selectById(PRODUCT_ID)).thenReturn(product(100));
        when(statsMapper.deductScoreById(STATS_ID, 100)).thenReturn(1);
        when(statsMapper.selectById(STATS_ID)).thenReturn(stats(1, 0, 30));

        Map<String, Object> result = service.redeemProduct(USER, null, PRODUCT_ID);

        ArgumentCaptor<GamificationScoreHistory> history = ArgumentCaptor.forClass(GamificationScoreHistory.class);
        verify(scoreHistoryMapper).insert(history.capture());
        assertEquals(-100, history.getValue().getAmount());
        assertEquals("redeem", history.getValue().getType());
        verify(userProductMapper).insert(any(GamificationUserProduct.class));
        assertEquals(30, result.get("remainingScore"));
    }

    @Test
    @DisplayName("完成执行：通过原子累加加分，不再整行覆盖写回")
    void onExecutionCompletedUsesAtomicUpdates() {
        when(statsMapper.selectById(STATS_ID)).thenReturn(stats(1, 10, 55));

        service.onExecutionCompleted(USER, null, 100L);

        // 默认奖励：10 经验 / 5 积分
        verify(statsMapper).addScoreExp(STATS_ID, 10, 5);
        // 经验不足以升级：等级不变、不扣经验
        // 首次完成：连续天数从 1 开始
        verify(statsMapper).applyLevelUp(STATS_ID, 0, 1, "bronze", 1);
        verify(statsMapper, never()).updateById(any(GamificationUserStats.class));
        ArgumentCaptor<GamificationScoreHistory> history = ArgumentCaptor.forClass(GamificationScoreHistory.class);
        verify(scoreHistoryMapper).insert(history.capture());
        assertEquals(5, history.getValue().getAmount());
        // 流水带上归属（这里是个人空间），才能按空间统计周榜 / 月榜
        assertNull(history.getValue().getOrgId());
    }

    @Test
    @DisplayName("完成组织内的 SOP：积分流水归属该组织")
    void scoreHistoryCarriesOrg() {
        GamificationUserStats orgStats = stats(1, 0, 55);
        orgStats.setOrgId(5L);
        when(statsMapper.selectOne(any())).thenReturn(orgStats);
        when(statsMapper.selectById(STATS_ID)).thenReturn(orgStats);

        service.onExecutionCompleted(USER, 5L, 100L);

        ArgumentCaptor<GamificationScoreHistory> history = ArgumentCaptor.forClass(GamificationScoreHistory.class);
        verify(scoreHistoryMapper).insert(history.capture());
        assertEquals(5L, history.getValue().getOrgId());
    }

    @Test
    @DisplayName("连续天数：当天重复不变、隔天加一、中断后重新开始")
    void streakRules() {
        LocalDate today = LocalDate.of(2026, 11, 28);

        // 从未活跃过：从 1 开始
        assertEquals(1, GamificationServiceImpl.nextStreak(null, 0, today));
        // 今天已经活跃过：保持不变
        assertEquals(3, GamificationServiceImpl.nextStreak(today.atTime(9, 0), 3, today));
        // 昨天活跃过：加一
        assertEquals(4, GamificationServiceImpl.nextStreak(today.minusDays(1).atTime(9, 0), 3, today));
        // 中断了几天：重新从 1 开始
        assertEquals(1, GamificationServiceImpl.nextStreak(today.minusDays(3).atTime(9, 0), 3, today));
    }

    @Test
    @DisplayName("周榜 / 月榜：统计周期内新获得的积分，而不是累计积分")
    void periodLeaderboardUsesScoreHistory() {
        Map<String, Object> row = new HashMap<>();
        row.put("userId", 8L);
        row.put("score", 42L);
        when(scoreHistoryMapper.sumEarnedByUserSince(any(), any())).thenReturn(List.of(row));
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(user(8L, "小王")));

        List<Map<String, Object>> weekly = service.getLeaderboard("week", null);

        assertEquals(1, weekly.size());
        assertEquals("小王", weekly.get(0).get("username"));
        assertEquals(42L, weekly.get(0).get("score"));
        // 分数来自周期内的积分流水
        verify(scoreHistoryMapper).sumEarnedByUserSince(any(), eq(null));
    }

    @Test
    @DisplayName("兑换：库存不足时拒绝，并把已扣的积分退回")
    void redeemRestoresScoreWhenStockRunsOut() {
        GamificationStoreProduct limited = product(100);
        limited.setStock(0);
        when(storeProductMapper.selectById(PRODUCT_ID)).thenReturn(limited);
        when(statsMapper.deductScoreById(STATS_ID, 100)).thenReturn(1);
        when(storeProductMapper.deductStock(PRODUCT_ID)).thenReturn(0);

        RuntimeException e = assertThrows(RuntimeException.class, () -> service.redeemProduct(USER, null, PRODUCT_ID));

        assertEquals("该商品已兑完", e.getMessage());
        // 积分已扣，需要原路退回
        verify(statsMapper).addScoreExp(STATS_ID, 0, 100);
        verify(scoreHistoryMapper, never()).insert(any(GamificationScoreHistory.class));
    }

    @Test
    @DisplayName("勋章：条件写成「指标 运算符 数值」时自动判断并颁发，不满足的不颁发")
    void badgesGrantedByConfiguredCondition() {
        GamificationBadgeDefinition tenDone = new GamificationBadgeDefinition();
        tenDone.setId(31L);
        tenDone.setBadgeKey("ten_done");
        tenDone.setName("十次执行");
        tenDone.setCondition("completed_count>=10");
        tenDone.setRewardScore(20);
        GamificationBadgeDefinition tooHigh = new GamificationBadgeDefinition();
        tooHigh.setId(32L);
        tooHigh.setBadgeKey("hundred");
        tooHigh.setName("百次执行");
        tooHigh.setCondition("completed_count >= 100");
        when(badgeDefMapper.selectList(any())).thenReturn(List.of(tenDone, tooHigh));
        // 累计完成 50 次
        when(executionMapper.selectCount(any())).thenReturn(50L);
        when(statsMapper.selectById(STATS_ID)).thenReturn(stats(1, 10, 55));

        service.onExecutionCompleted(USER, null, 100L);

        ArgumentCaptor<GamificationUserBadge> badgeCaptor = ArgumentCaptor.forClass(GamificationUserBadge.class);
        verify(userBadgeMapper, times(1)).insert(badgeCaptor.capture());
        assertEquals(31L, badgeCaptor.getValue().getBadgeId());
        // 勋章自带的积分奖励
        verify(statsMapper).addScoreExp(STATS_ID, 0, 20);
        verify(notificationService).createAndDispatch(eq(USER), eq("badge_unlocked"), any(), any(), any(), any());
    }

    @Test
    @DisplayName("勋章：内置徽章的条件是文字说明时，按默认条件判断")
    void builtinBadgeFallsBackToDefaultRule() {
        GamificationBadgeDefinition streak = new GamificationBadgeDefinition();
        streak.setId(41L);
        streak.setBadgeKey("streak_lover");
        streak.setName("坚持七天");
        streak.setCondition("连续 7 天完成 SOP");   // 纯文字，无法自动判断
        when(badgeDefMapper.selectList(any())).thenReturn(List.of(streak));
        when(executionMapper.selectCount(any())).thenReturn(0L);
        // 上一次活跃是昨天且已连续 6 天，本次完成后连续 7 天
        GamificationUserStats before = stats(1, 0, 55);
        before.setStreakDays(6);
        before.setLastActiveAt(LocalDate.now().minusDays(1).atTime(9, 0));
        when(statsMapper.selectOne(any())).thenReturn(before);
        when(statsMapper.selectById(STATS_ID)).thenReturn(stats(1, 10, 55));

        service.onExecutionCompleted(USER, null, 100L);

        ArgumentCaptor<GamificationUserBadge> badgeCaptor = ArgumentCaptor.forClass(GamificationUserBadge.class);
        verify(userBadgeMapper).insert(badgeCaptor.capture());
        assertEquals(41L, badgeCaptor.getValue().getBadgeId());
        verify(statsMapper).applyLevelUp(eq(STATS_ID), eq(0), eq(1), anyString(), eq(7));
    }

    @Test
    @DisplayName("完成执行：经验足够时升级并只扣除升级消耗的经验")
    void onExecutionCompletedLevelsUp() {
        // 累加后经验 250：L1 需 100 → 升到 L2 剩 150；L2 需 200，不足
        when(statsMapper.selectById(STATS_ID)).thenReturn(stats(1, 250, 55));

        service.onExecutionCompleted(USER, null, 100L);

        verify(statsMapper).applyLevelUp(eq(STATS_ID), eq(100), eq(2), anyString(), anyInt());
    }

    @Test
    @DisplayName("下架商品不能兑换")
    void inactiveProductCannotBeRedeemed() {
        GamificationStoreProduct product = product(100);
        product.setActive(false);
        when(storeProductMapper.selectById(PRODUCT_ID)).thenReturn(product);

        assertThrows(RuntimeException.class, () -> service.redeemProduct(USER, null, PRODUCT_ID));
        verify(statsMapper, never()).deductScoreById(anyLong(), anyInt());
    }

    @Test
    void seasonThresholds() {
        assertEquals("等待启航", GamificationServiceImpl.seasonTitle(0));
        assertEquals("启航者", GamificationServiceImpl.seasonTitle(1));
        assertEquals("启航者", GamificationServiceImpl.seasonTitle(99));
        assertEquals("远航者", GamificationServiceImpl.seasonTitle(100));
        assertEquals("领航者", GamificationServiceImpl.seasonTitle(300));
    }

    @Test
    void personalSeasonDoesNotLoadTeams() {
        when(executionMapper.selectCount(any())).thenReturn(3L);
        var result = service.season(USER, null);
        assertEquals(3L, result.get("completed"));
        assertEquals(List.of(), result.get("teams"));
        verify(scoreHistoryMapper, never()).teamSeason(any(), any(), any());
    }

    @Test
    void orgSeasonUsesTheSameMonthForTeamsAndUser() {
        var first = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        var end = first.plusMonths(1);
        when(scoreHistoryMapper.earned(USER, 8L, first, end)).thenReturn(120L);
        var result = service.season(USER, 8L);
        assertEquals("远航者", result.get("title"));
        verify(scoreHistoryMapper).teamSeason(8L, first, end);
    }

    @Test
    void activeStreakExpiresAfterMissedDay() {
        LocalDate today = LocalDate.of(2026, 12, 13);
        assertEquals(0, GamificationServiceImpl.activeStreak(null, null, today));
        assertEquals(0, GamificationServiceImpl.activeStreak(today.minusDays(2).atTime(23, 59), 7, today));
        assertEquals(7, GamificationServiceImpl.activeStreak(today.minusDays(1).atStartOfDay(), 7, today));
        assertEquals(8, GamificationServiceImpl.activeStreak(today.atStartOfDay(), 8, today));
    }
}
