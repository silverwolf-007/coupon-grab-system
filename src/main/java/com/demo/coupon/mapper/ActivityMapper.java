package com.demo.coupon.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.demo.coupon.entity.Activity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ActivityMapper extends BaseMapper<Activity> {

    @Update("UPDATE activity SET remain_stock = remain_stock - 1 WHERE id = #{id} AND remain_stock > 0")
    int decrRemainStock(Long id);
}
