package com.demo.coupon.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.coupon.common.BizException;
import com.demo.coupon.common.ErrorCodes;
import com.demo.coupon.config.AppProperties;
import com.demo.coupon.dto.CreateRedPacketRequest;
import com.demo.coupon.dto.GrabResult;
import com.demo.coupon.entity.RedPacket;
import com.demo.coupon.entity.UserRedPacket;
import com.demo.coupon.lock.RedisDistributedLock;
import com.demo.coupon.mapper.RedPacketMapper;
import com.demo.coupon.mapper.UserRedPacketMapper;
import com.demo.coupon.mq.GrabEventPublisher;
import com.demo.coupon.mq.GrabPersistService;
import com.demo.coupon.mq.GrabRedPacketMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class RedPacketService {

    public static final String ALGO_DOUBLE_AVG = "double_avg";
    public static final String ALGO_SKEWED = "skewed";

    private final RedPacketMapper redPacketMapper;
    private final UserRedPacketMapper userRedPacketMapper;
    private final RedPacketRedisStore redisStore;
    private final RedisDistributedLock distributedLock;
    private final GrabPersistService grabPersistService;
    private final AppProperties appProperties;
    private final ObjectProvider<GrabEventPublisher> grabEventPublisher;

    public RedPacketService(RedPacketMapper redPacketMapper,
                            UserRedPacketMapper userRedPacketMapper,
                            RedPacketRedisStore redisStore,
                            RedisDistributedLock distributedLock,
                            GrabPersistService grabPersistService,
                            AppProperties appProperties,
                            ObjectProvider<GrabEventPublisher> grabEventPublisher) {
        this.redPacketMapper = redPacketMapper;
        this.userRedPacketMapper = userRedPacketMapper;
        this.redisStore = redisStore;
        this.distributedLock = distributedLock;
        this.grabPersistService = grabPersistService;
        this.appProperties = appProperties;
        this.grabEventPublisher = grabEventPublisher;
    }

    public RedPacket create(CreateRedPacketRequest req) {
        String lockKey = "create:redpacket:" + (req.getId() != null ? req.getId() : req.getName());
        return distributedLock.executeWithLock(lockKey, Duration.ofSeconds(5), () -> doCreate(req));
    }

    @Transactional
    protected RedPacket doCreate(CreateRedPacketRequest req) {
        if (!req.getEndTime().isAfter(req.getStartTime())) {
            throw new BizException(ErrorCodes.BAD_REQUEST, "结束时间必须晚于开始时间");
        }
        if (req.getTotalAmount() < req.getTotalCount()) {
            throw new BizException(ErrorCodes.BAD_REQUEST,
                    "总金额(分)不能小于红包个数，否则无法保证每人至少 1 分");
        }
        String algorithm = normalizeAlgorithm(req.getAlgorithm());
        RedPacket rp = new RedPacket();
        rp.setName(req.getName());
        rp.setTotalAmount(req.getTotalAmount());
        rp.setRemainAmount(req.getTotalAmount());
        rp.setTotalCount(req.getTotalCount());
        rp.setRemainCount(req.getTotalCount());
        rp.setAlgorithm(algorithm);
        rp.setStartTime(req.getStartTime());
        rp.setEndTime(req.getEndTime());
        rp.setStatus("ONLINE");
        rp.setCreatedAt(LocalDateTime.now());
        rp.setUpdatedAt(LocalDateTime.now());
        Long assignedId = resolveNewId(req.getId(), req.getIdMode());
        if (assignedId != null) {
            rp.setId(assignedId);
        }
        redPacketMapper.insert(rp);
        redisStore.initPool(rp.getId(), rp.getTotalAmount(), rp.getTotalCount(), algorithm);
        return rp;
    }

    @Transactional
    public void delete(long id) {
        RedPacket rp = redPacketMapper.selectById(id);
        if (rp == null) {
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "红包不存在");
        }
        userRedPacketMapper.delete(
                new LambdaQueryWrapper<UserRedPacket>().eq(UserRedPacket::getRedPacketId, id));
        redPacketMapper.deleteById(id);
        redisStore.deletePool(id);
    }

    public UserRedPacket findUserGrab(long redPacketId, long userId) {
        return findGrab(redPacketId, userId);
    }

    private String normalizeAlgorithm(String algorithm) {
        if (algorithm == null || algorithm.isBlank()) {
            return ALGO_SKEWED;
        }
        if (ALGO_DOUBLE_AVG.equalsIgnoreCase(algorithm) || ALGO_SKEWED.equalsIgnoreCase(algorithm)) {
            return algorithm.toLowerCase();
        }
        throw new BizException(ErrorCodes.BAD_REQUEST, "algorithm 仅支持 double_avg 或 skewed");
    }

    private Long resolveNewId(Long requestedId, String idMode) {
        if (requestedId != null) {
            if (redPacketMapper.selectById(requestedId) != null) {
                throw new BizException(ErrorCodes.BAD_REQUEST, "红包 ID 已存在: " + requestedId);
            }
            return requestedId;
        }
        if ("random".equalsIgnoreCase(idMode)) {
            for (int i = 0; i < 20; i++) {
                long candidate = ThreadLocalRandom.current().nextLong(100_000L, 9_999_999_999L);
                if (redPacketMapper.selectById(candidate) == null) {
                    return candidate;
                }
            }
            throw new BizException(ErrorCodes.SERVER, "随机 ID 生成失败，请重试");
        }
        return null;
    }

    public Map<String, Object> getDetail(long id) {
        RedPacket rp = redPacketMapper.selectById(id);
        if (rp == null) {
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "红包不存在");
        }
        Map<String, Long> pool = redisStore.getPool(id);
        Map<String, Object> m = new HashMap<>();
        m.put("redPacket", rp);
        m.put("redisPool", pool);
        m.put("phase", resolvePhase(rp, pool));
        return m;
    }

    /**
     * 抢红包：幂等 → Lua 拆金额 → MQ 异步入库（或同步落库）→ 失败回滚 Redis。
     */
    public GrabResult grab(long redPacketId, long userId) {
        RedPacket rp = redPacketMapper.selectById(redPacketId);
        if (rp == null) {
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "红包不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(rp.getStartTime())) {
            throw new BizException(ErrorCodes.NOT_STARTED, "红包未开始");
        }
        if (now.isAfter(rp.getEndTime())) {
            throw new BizException(ErrorCodes.ENDED, "红包已结束");
        }

        UserRedPacket existed = findGrab(redPacketId, userId);
        if (existed != null) {
            throw new BizException(ErrorCodes.ALREADY_GRABBED, "已抢过该红包");
        }

        Duration ttl = Duration.between(now, rp.getEndTime().plusDays(1));
        if (ttl.isNegative() || ttl.isZero()) {
            ttl = Duration.ofDays(1);
        }
        if (!redisStore.tryIdempotent(redPacketId, userId, ttl)) {
            throw new BizException(ErrorCodes.ALREADY_GRABBED, "已抢过该红包");
        }

        long amount = redisStore.grabAtomic(redPacketId);
        if (amount == -2) {
            redisStore.clearIdempotent(redPacketId, userId);
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "红包池未初始化");
        }
        if (amount < 0) {
            redisStore.clearIdempotent(redPacketId, userId);
            throw new BizException(ErrorCodes.SOLD_OUT, "红包已抢完");
        }

        UserRedPacket record = buildRecord(redPacketId, userId, amount, now);
        GrabRedPacketMessage message = new GrabRedPacketMessage(redPacketId, userId, amount, now);

        if (appProperties.getMq().isEnabled()) {
            try {
                GrabEventPublisher publisher = grabEventPublisher.getIfAvailable();
                if (publisher == null) {
                    throw new BizException(ErrorCodes.SERVER, "MQ 未就绪，请检查 RabbitMQ");
                }
                publisher.publishRedPacket(message);
                return GrabResult.fromRedPacket(record, "ASYNC_MQ");
            } catch (RuntimeException ex) {
                redisStore.rollbackGrab(redPacketId, amount);
                redisStore.clearIdempotent(redPacketId, userId);
                throw ex;
            }
        }

        try {
            grabPersistService.persistRedPacket(message);
            UserRedPacket saved = findGrab(redPacketId, userId);
            return GrabResult.fromRedPacket(saved != null ? saved : record, "SYNC");
        } catch (DataIntegrityViolationException dup) {
            redisStore.rollbackGrab(redPacketId, amount);
            redisStore.clearIdempotent(redPacketId, userId);
            throw new BizException(ErrorCodes.ALREADY_GRABBED, "已抢过该红包");
        } catch (RuntimeException ex) {
            redisStore.rollbackGrab(redPacketId, amount);
            redisStore.clearIdempotent(redPacketId, userId);
            throw ex;
        }
    }

    public List<UserRedPacket> listByUser(long userId) {
        return userRedPacketMapper.selectList(
                new LambdaQueryWrapper<UserRedPacket>()
                        .eq(UserRedPacket::getUserId, userId)
                        .orderByDesc(UserRedPacket::getGrabbedAt));
    }

    public List<UserRedPacket> listByRedPacket(long redPacketId) {
        return userRedPacketMapper.selectList(
                new LambdaQueryWrapper<UserRedPacket>()
                        .eq(UserRedPacket::getRedPacketId, redPacketId)
                        .orderByDesc(UserRedPacket::getGrabbedAt));
    }

    public List<RedPacket> listAll() {
        return redPacketMapper.selectList(
                new LambdaQueryWrapper<RedPacket>().orderByDesc(RedPacket::getId));
    }

    public Map<String, Object> verify(long id) {
        RedPacket rp = redPacketMapper.selectById(id);
        if (rp == null) {
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "红包不存在");
        }
        Long distributed = redPacketMapper.sumDistributedAmount(id);
        Long grabbed = redPacketMapper.grabbedCount(id);
        Map<String, Long> pool = redisStore.getPool(id);
        long redisRemainAmount = pool == null ? -1 : pool.get("amount");
        long redisRemainCount = pool == null ? -1 : pool.get("count");

        long dist = distributed == null ? 0 : distributed;
        long grabCnt = grabbed == null ? 0 : grabbed;
        boolean amountOk = redisRemainAmount >= 0
                && dist + redisRemainAmount == rp.getTotalAmount();
        boolean countOk = redisRemainCount >= 0
                && grabCnt + redisRemainCount == rp.getTotalCount();

        Map<String, Object> m = new HashMap<>();
        m.put("redPacketId", id);
        m.put("totalAmount", rp.getTotalAmount());
        m.put("totalCount", rp.getTotalCount());
        m.put("algorithm", rp.getAlgorithm());
        m.put("distributedAmount", dist);
        m.put("grabbedCount", grabCnt);
        m.put("redisRemainAmount", redisRemainAmount);
        m.put("redisRemainCount", redisRemainCount);
        m.put("amountConsistent", amountOk);
        m.put("countConsistent", countOk);
        m.put("verdict", amountOk && countOk ? "PASS" : "FAIL");
        return m;
    }

    private UserRedPacket buildRecord(long redPacketId, long userId, long amount, LocalDateTime now) {
        UserRedPacket record = new UserRedPacket();
        record.setRedPacketId(redPacketId);
        record.setUserId(userId);
        record.setAmount(amount);
        record.setGrabbedAt(now);
        return record;
    }

    private UserRedPacket findGrab(long redPacketId, long userId) {
        return userRedPacketMapper.selectOne(
                new LambdaQueryWrapper<UserRedPacket>()
                        .eq(UserRedPacket::getRedPacketId, redPacketId)
                        .eq(UserRedPacket::getUserId, userId));
    }

    private String resolvePhase(RedPacket rp, Map<String, Long> pool) {
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(rp.getStartTime())) {
            return "NOT_STARTED";
        }
        if (now.isAfter(rp.getEndTime())) {
            return "ENDED";
        }
        if (pool != null && pool.get("count") != null && pool.get("count") <= 0) {
            return "SOLD_OUT";
        }
        return "RUNNING";
    }
}
