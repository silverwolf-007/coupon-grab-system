# 防超发原理说明

## 核心结论

| 问题 | 答案 |
|---|---|
| 是否只有空框架？ | 否。抢券路径（幂等 → Lua 扣库存 → 写库 → 失败回滚）已闭环。 |
| 能否验证高并发正确性？ | 能验证**不超发**（本机数百～万级线程 JMeter 压测）。 |
| 代码行数与正确性的关系 | 防超发依赖 Redis 单线程 + Lua 原子脚本，而非 Service 层堆行数。 |

---

## 关键实现点

1. **`decr_stock.lua`**  
   在 Redis 里：`库存>0 才 DECR`。同一时刻多个客户端请求，Redis 串行执行脚本，不会出现两人同时看到库存=1 都扣成功。

2. **幂等 `SETNX coupon:idempotent:{活动}:{用户}`**  
   同一用户并发点两次，只有一个占坑成功，另一个返回「已领取」。

3. **DB `UNIQUE(activity_id, user_id)`**  
   即便 Redis 幂等异常，数据库也不允许同人领两次。

4. **写库失败 → `INCR` 回滚库存**  
   避免「Redis 扣了、库没写上」导致库存永久变少。

超发判定：

> `COUNT(user_coupon WHERE activity_id=?) ≤ total_stock`

---

## 本机验证

### 方式一：进程内并发自检

```http
POST /api/probe/concurrency?stock=100&threads=500
```

期望返回：

- `noOversell: true`
- `verdict` 含 `PASS`
- `dbCouponCount ≤ stock`

### 方式二：JMeter 压测

见 `loadtest/README.md`，用不同 `userId` 发压后执行 SQL 或调用 `/verify` 验数。

---

## 项目范围说明

本项目聚焦单机环境下的抢兑正确性与常见后端组件（Redis、MQ、限流、分布式锁）。未包含：独立 API 网关、分库分表、链路追踪、验证码、真实支付等生产级周边能力。
