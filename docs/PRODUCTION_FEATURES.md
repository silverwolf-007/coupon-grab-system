# 生产化增强说明（MQ / 限流 / 分布式锁 / 偏态红包）

## 1. Redis 在本项目里是什么？

**不是**「把 MySQL 查出来缓存在 Redis 里」那种读缓存。

Redis 承担的是 **高并发写路径**：

| 能力 | Redis 作用 |
|------|------------|
| 抢券库存 | `coupon:stock:{id}` + Lua 原子 DECR |
| 抢红包池 | `redpacket:pool:{id}` Hash + Lua 随机拆金额 |
| 幂等 | SETNX 占位，防同用户重复提交 |
| 限流 | ZSET 滑动窗口 |
| 分布式锁 | SET NX PX + Lua 安全释放 |

MySQL 是 **持久化与对账**，不是并发扣减的主战场。

---

## 2. MQ 削峰 + 异步入库（RabbitMQ）

### 做什么？

秒杀/抢券高峰时，HTTP 线程如果同步写 MySQL，连接池和磁盘 IO 会先扛不住。

**改造后流程：**

```
请求 → 校验 → Redis 扣库存/拆红包（毫秒级）
     → 发 RabbitMQ 消息（削峰）
     → 立即返回 GrabResult（persistMode=ASYNC_MQ）
消费者 → 分布式锁 → INSERT MySQL
失败重试 3 次 → 死信队列 DLQ → 回滚 Redis 库存/金额
```

### 队列

| 名称 | 用途 |
|------|------|
| `grab.coupon.queue` | 券领取异步入库 |
| `grab.redpacket.queue` | 红包异步入库 |
| `*.dlq` | 最终失败补偿 |

### 配置

```yaml
app:
  mq:
    enabled: true   # false 则走同步落库
spring:
  rabbitmq:
    host: 127.0.0.1
    port: 5672
```

**无 RabbitMQ 时**：启动加 `--spring.profiles.active=nomq`，或 `app.mq.enabled=false` + 排除 Rabbit 自动配置（见 `application-nomq.yml`）。

---

## 3. 网关限流（应用内拦截器）

### 做什么？

防止单用户/单 IP 在 1 秒内刷几千次 `POST */grab`，把 Tomcat 和 Redis 打满。

**不是**独立 Nginx/Kong 网关，而是 Spring `HandlerInterceptor` + Redis 滑动窗口，在应用层实现与网关限流类似的效果。

| 维度 | 默认 |
|------|------|
| 每用户 | 1 秒 20 次 |
| 每 IP | 1 秒 50 次 |

超限返回 `1006`：`请求过于频繁，请稍后再试`。

### 验证码是干什么的？

生产环境常用验证码做人机校验。本项目通过 **userId + 限流 + 幂等** 防刷，未接入验证码模块。

---

## 4. 分布式锁（Redis）

### 做什么？

多实例部署时，同一时刻只有一个节点执行：

- 创建活动/红包（防重复提交）
- 定时过期任务
- MQ 消费者落库（同 user+活动 串行）

**注意**：抢库存仍用 **Lua 原子脚本**，不用锁替代（锁会更慢）。

实现：`lock_acquire.lua` / `lock_release.lua`，token 校验防误删。

---

## 5. 偏态红包算法

| algorithm | 说明 |
|-----------|------|
| `skewed`（默认） | 早期剩余多时 multiplier 更大 + sqrt 偏向上界，更容易出大包 |
| `double_avg` | 经典二倍均值，分布更均匀 |

创建红包时传 `"algorithm": "skewed"` 或 `"double_avg"`。

金额守恒仍由 `GET /api/red-packets/{id}/verify` 校验。

---

## 6. 未实现范围

| 项 | 说明 |
|----|------|
| JWT 登录 | 使用请求头 `X-User-Id` 标识用户 |
| 微服务拆分 | 单体 Spring Boot |
| 分库分表 | 数据量未到需要分片的规模 |
| 链路追踪 | 未接入 APM |
| 真实支付 | 超出本项目范围 |

---

## 7. 启动检查清单

1. MySQL + Redis + **RabbitMQ**（MQ 开启时）
2. 执行 `sql/schema.sql`；已有库执行 `sql/migration_v2.sql`
3. `mvn spring-boot:run`
4. 抢成功后看日志：`coupon persisted async` / `red packet persisted async`
