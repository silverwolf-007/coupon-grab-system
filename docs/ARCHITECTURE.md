# 架构说明

## 目标

高并发抢券场景下：**成功领取数 ≤ 总库存**，同一用户（N=1）不重复成功。

## 组件

```
浏览器/压测工具
    → Spring Boot API
         → Redis（库存 / 幂等 / 限流 / 锁）
         → RabbitMQ（异步入库，可选）
         → MySQL（活动 / 领取记录）
```

## Redis Key

| Key | 含义 |
|---|---|
| `coupon:stock:{activityId}` | 剩余库存（字符串整数） |
| `coupon:idempotent:{activityId}:{userId}` | 幂等占位 |
| `redpacket:pool:{id}` | Hash：amount/count/total_count/algo |
| `redpacket:idempotent:{id}:{userId}` | 红包幂等 |
| `ratelimit:grab:user:{userId}` | 抢接口用户限流 |
| `ratelimit:grab:ip:{ip}` | 抢接口 IP 限流 |
| `lock:*` | 分布式锁（创建/定时/MQ 落库） |

## 抢兑主路径

```
限流 → 幂等 SETNX → Lua 扣减/拆包 → RabbitMQ 异步入库 → 立即返回
                                      ↓
                              Consumer + 分布式锁 → MySQL
                                      ↓ 失败
                              DLQ → Redis 补偿回滚
```

同步模式（`app.mq.enabled=false` 或 `nomq` profile）：Lua 后直接 `GrabPersistService` 写库。

## 为何主路径用 Lua 而不是「锁 + 多步」

- `GET` 再 `DECR` 非原子，并发下可能超卖。
- Lua 在 Redis 单线程内执行「判断 + 扣减」，保证原子。
- 分布式锁能串行化，但更重；库存场景优先原子脚本。

## 失败回滚

Redis 已扣、DB 插入失败时：

1. `INCR` 补回库存
2. 删除幂等键（允许用户重试）
3. 返回失败

MQ 模式下由消费者落库；失败消息进入 DLQ 后触发 Redis 补偿回滚。

## 双保险

1. Redis 挡住绝大部分超发
2. DB 唯一索引 `(activity_id, user_id)` 挡住重复领取
3. `UPDATE remain_stock = remain_stock - 1 WHERE remain_stock > 0` 仅作辅助，**不以 DB 为并发主路径**
