package com.demo.coupon.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface UserQueryMapper {

    @Select("""
            SELECT DISTINCT user_id FROM (
              SELECT user_id FROM user_red_packet
              UNION
              SELECT user_id FROM user_coupon
            ) t
            WHERE CAST(user_id AS CHAR) LIKE CONCAT('%', #{keyword}, '%')
            ORDER BY user_id
            LIMIT 500
            """)
    List<Long> searchUserIds(String keyword);
}
