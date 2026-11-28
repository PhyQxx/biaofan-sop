package com.biaofan.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.biaofan.entity.GamificationStoreProduct;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
/**
 * 积分商城商品Mapper接口
 *
 * <p>用于访问 gamification_store_product 表，提供积分商城商品的基本CRUD操作</p>
 *
 * @author biaofan
 * @see BaseMapper
 */
@Mapper
public interface GamificationStoreProductMapper extends BaseMapper<GamificationStoreProduct> {

    /**
     * 原子扣减库存
     *
     * @param id 商品ID
     * @return 影响行数，0 表示库存已为 0
     */
    @Update("UPDATE gamification_store_product SET stock = stock - 1 WHERE id = #{id} AND stock > 0")
    int deductStock(@Param("id") Long id);
}
