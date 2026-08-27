package com.demo.coupon.service;

import com.demo.coupon.mapper.UserQueryMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class UserQueryService {

    private static final List<Long> PRESET = List.of(
            10001L, 10002L, 10003L, 10004L, 10005L,
            10006L, 10007L, 10008L, 10009L, 10010L);

    private final UserQueryMapper userQueryMapper;

    public UserQueryService(UserQueryMapper userQueryMapper) {
        this.userQueryMapper = userQueryMapper;
    }

    /**
     * 按关键字搜索用户 ID：数据库已出现过的用户 + 预设 + 本地常用（由前端合并）。
     */
    public List<Long> search(String keyword) {
        Set<Long> ids = new LinkedHashSet<>();
        if (keyword == null || keyword.isBlank()) {
            ids.addAll(PRESET);
            List<Long> fromDb = userQueryMapper.searchUserIds("");
            if (fromDb != null) {
                ids.addAll(fromDb);
            }
            return new ArrayList<>(ids);
        }
        String kw = keyword.trim();
        for (Long id : PRESET) {
            if (String.valueOf(id).contains(kw)) {
                ids.add(id);
            }
        }
        List<Long> fromDb = userQueryMapper.searchUserIds(kw);
        if (fromDb != null) {
            ids.addAll(fromDb);
        }
        // JMeter 压测常用 userId 区间 10001–10200
        if (kw.matches("\\d{1,4}")) {
            for (long id = 10001L; id <= 10200L; id++) {
                if (String.valueOf(id).contains(kw)) {
                    ids.add(id);
                }
            }
        }
        if (kw.matches("\\d+")) {
            ids.add(Long.parseLong(kw));
        }
        List<Long> sorted = new ArrayList<>(ids);
        sorted.sort(Long::compareTo);
        return sorted;
    }
}
