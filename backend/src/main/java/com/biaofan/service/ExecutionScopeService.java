package com.biaofan.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.biaofan.entity.SopExecution;
import com.biaofan.exception.ForbiddenException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 执行记录的可见范围
 * - 我的：自己执行的、自己创建的 SOP 的、自己担任管理员的组织内的
 * - 组织：该组织全部 SOP 的执行记录（需为组织成员）
 */
@Service
@RequiredArgsConstructor
public class ExecutionScopeService {

    private final OrganizationService organizationService;

    /**
     * 已解析的可见范围，解析一次后可重复构造查询条件
     */
    public static class Scope {
        private final Long userId;
        /** 可见 SOP 的子查询 */
        private final String sopSubQuery;
        /** 是否包含"自己执行的"记录（组织范围不包含） */
        private final boolean includeOwnExecutions;

        private Scope(Long userId, String sopSubQuery, boolean includeOwnExecutions) {
            this.userId = userId;
            this.sopSubQuery = sopSubQuery;
            this.includeOwnExecutions = includeOwnExecutions;
        }

        /**
         * 构造带范围条件的查询包装器，调用方可继续追加条件
         */
        public LambdaQueryWrapper<SopExecution> query() {
            LambdaQueryWrapper<SopExecution> q = new LambdaQueryWrapper<>();
            if (includeOwnExecutions) {
                q.and(w -> w.eq(SopExecution::getExecutorId, userId)
                        .or().inSql(SopExecution::getSopId, sopSubQuery));
            } else {
                q.inSql(SopExecution::getSopId, sopSubQuery);
            }
            return q;
        }
    }

    /**
     * orgId 为空取"我的"范围，否则取组织范围（需为组织成员）
     */
    public Scope resolve(Long userId, Long orgId) {
        return orgId == null ? mine(userId) : ofOrg(userId, orgId);
    }

    /**
     * 当前用户可见的执行记录
     */
    public Scope mine(Long userId) {
        return new Scope(userId, manageableSopSubQuery(userId), true);
    }

    /**
     * 指定组织的执行记录，非成员抛出 403
     */
    public Scope ofOrg(Long userId, Long orgId) {
        if (!organizationService.isMember(userId, orgId)) {
            throw new ForbiddenException("无权查看该组织的执行记录");
        }
        return new Scope(userId, "SELECT id FROM sop WHERE org_id = " + orgId, false);
    }

    /**
     * 当前用户可管理的执行记录子查询（SOP 创建者或所在组织管理员）
     * 可直接用于 inSql / in 类条件
     */
    public String manageableExecutionSubQuery(Long userId) {
        return "SELECT id FROM sop_execution WHERE sop_id IN (" + manageableSopSubQuery(userId) + ")";
    }

    /**
     * 当前用户创建的、或所在组织（担任管理员）的 SOP 子查询
     * 子查询中的 ID 均来自服务端（当前登录用户与数据库中的组织 ID），为数值型，无注入风险
     */
    private String manageableSopSubQuery(Long userId) {
        String subQuery = "SELECT id FROM sop WHERE user_id = " + userId;
        List<Long> adminOrgIds = organizationService.listAdminOrgIds(userId);
        if (!adminOrgIds.isEmpty()) {
            subQuery += " OR org_id IN (" + adminOrgIds.stream().map(String::valueOf).collect(Collectors.joining(",")) + ")";
        }
        return subQuery;
    }
}
