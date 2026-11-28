package com.biaofan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.biaofan.entity.SopExecution;
import org.apache.ibatis.annotations.Mapper;

/**
 * SOP执行记录Mapper接口
 * 
 * 提供SOP执行记录的数据库访问层操作，继承MyBatis-Plus的BaseMapper。
 * 记录SOP任务的执行情况，包括待执行、执行中、已完成等状态。
 * 统计类查询统一在 DashboardStatsServiceImpl 中按可见范围聚合。
 */
@Mapper
public interface SopExecutionMapper extends BaseMapper<SopExecution> {
}
