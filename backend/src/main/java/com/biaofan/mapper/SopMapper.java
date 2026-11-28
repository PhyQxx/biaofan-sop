package com.biaofan.mapper;

import java.util.List;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.biaofan.entity.Sop;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * SOP标准操作规程Mapper接口
 * 
 * 提供SOP主数据的数据库访问层操作，继承MyBatis-Plus的BaseMapper。
 * 可使用BaseMapper提供的标准CRUD方法，以及自定义的查询方法。
 */
@Mapper
public interface SopMapper extends BaseMapper<Sop> {

    /**
     * 回收站：查询用户创建的、已软删除的 SOP（4.8）
     * 实体带 @TableLogic，常规查询自动过滤 deleted=0，因此这里用原生 SQL
     */
    @Select("SELECT * FROM sop WHERE deleted = 1 AND user_id = #{userId} ORDER BY updated_at DESC")
    List<Sop> selectDeletedByUser(@org.apache.ibatis.annotations.Param("userId") Long userId);

    /**
     * 回收站恢复（4.8）
     * @return 影响行数
     */
    @Update("UPDATE sop SET deleted = 0 WHERE id = #{id} AND user_id = #{userId} AND deleted = 1")
    int restoreDeleted(@org.apache.ibatis.annotations.Param("id") Long id, @org.apache.ibatis.annotations.Param("userId") Long userId);

    /**
     * 彻底删除（回收站清除，4.8）
     * @return 影响行数
     */
    @Delete("DELETE FROM sop WHERE id = #{id} AND user_id = #{userId} AND deleted = 1")
    int purgeDeleted(@org.apache.ibatis.annotations.Param("id") Long id, @org.apache.ibatis.annotations.Param("userId") Long userId);
}
