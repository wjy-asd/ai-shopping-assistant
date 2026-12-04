package com.example.aixiaogou.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.aixiaogou.entity.ProductEntity;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ProductMapper extends BaseMapper<ProductEntity> {

    @Select("SELECT * FROM product WHERE id = #{productId} FOR UPDATE")
    ProductEntity selectByIdForUpdate(@Param("productId") Long productId);

    /** 数据库原子扣库存：只有库存足够时才会更新，避免并发 checkout 超卖。 */
    @Update("UPDATE product SET stock = stock - #{quantity} WHERE id = #{productId} AND stock >= #{quantity}")
    int decrementStockIfEnough(Long productId, Integer quantity);

    /** 取消订单时原子恢复库存，避免基于过期 ProductEntity 覆盖并发库存变化。 */
    @Update("UPDATE product SET stock = stock + #{quantity} WHERE id = #{productId}")
    int incrementStock(Long productId, Integer quantity);
}
