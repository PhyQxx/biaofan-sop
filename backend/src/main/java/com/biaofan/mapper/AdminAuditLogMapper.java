package com.biaofan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.biaofan.entity.AdminAuditLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 管理员审计日志 Mapper
 */
@Mapper
public interface AdminAuditLogMapper extends BaseMapper<AdminAuditLog> {
}
