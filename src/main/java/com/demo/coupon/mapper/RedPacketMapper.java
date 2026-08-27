package com.demo.coupon.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.demo.coupon.entity.RedPacket;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface RedPacketMapper extends BaseMapper<RedPacket> {

    @Update("UPDATE red_packet SET remain_amount = remain_amount - #{amount}, remain_count = remain_count - 1 "
            + "WHERE id = #{id} AND remain_count > 0 AND remain_amount >= #{amount}")
    int claim(Long id, long amount);

    @Select("SELECT COALESCE(SUM(amount), 0) FROM user_red_packet WHERE red_packet_id = #{id}")
    Long sumDistributedAmount(Long id);

    @Select("SELECT COUNT(*) FROM user_red_packet WHERE red_packet_id = #{id}")
    Long grabbedCount(Long id);
}
