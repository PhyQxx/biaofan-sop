package com.biaofan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.biaofan.entity.OrganizationJoinRequest;
import org.apache.ibatis.annotations.Mapper;

/**
 * 加入组织审批申请 Mapper
 */
@Mapper
public interface OrganizationJoinRequestMapper extends BaseMapper<OrganizationJoinRequest> {
}
