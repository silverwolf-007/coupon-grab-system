# 优惠券 / 红包抢兑系统

高并发场景下的优惠券与拼手气红包抢兑后端：Redis Lua 防超发、RabbitMQ 异步入库、分布式锁、滑动窗口限流、偏态红包算法。

前端入口：`http://localhost:8080/`

---

## 环境要求（本机已验证版本）

| 组件 | 版本 / 说明 |
|------|-------------|
| **JDK** | **17**（`pom.xml` 指定；推荐 IDEA 项目 SDK 选 17。本机若用 JDK 25 可运行，但控制台会有依赖库的兼容性 WARN） |
| **Maven** | 3.9+ |
| **Spring Boot** | 3.2.5 |
| **MySQL** | 8.x，库名 `coupon_grab` |
| **Redis** | 6.x / 7.x（Windows 可用 Memurai，默认端口 **6379**） |
| **RabbitMQ** | 4.x（本机：**Erlang 27.3** + **RabbitMQ 4.3.5**，AMQP **5672**，管理插件可选 **15672**） |
| **JMeter**（压测） | **5.6.3**（非运行时依赖） |

### 无 RabbitMQ 时

使用 `nomq` profile，抢成功改为同步写 MySQL：

```bash
# IDEA：Active profiles 填 nomq
# 或命令行
java -jar target/coupon-grab-0.1.0.jar --spring.profiles.active=nomq
```

---

## 快速启动

### 1. 初始化数据库

```bash
mysql -u root -p < sql/schema.sql
# 若库已存在且缺少 algorithm 字段
mysql -u root -p < sql/migration_v2.sql
```

### 2. 修改连接配置

编辑 `src/main/resources/application.yml`：

- MySQL：`spring.datasource.url / username / password`
- Redis：`spring.data.redis.host / port`
- RabbitMQ：`spring.rabbitmq.*`（MQ 开启时）

也可通过环境变量覆盖，例如 `MYSQL_PASSWORD`。

### 3. IDEA 运行

1. 用 IDEA 打开本项目（Maven 项目）
2. 运行配置选 **`.run/CouponApplication`**（已附带 JVM 参数，减少 JDK 25 下的红色 WARN）
3. 日常开发：不填 profile  
4. **压测前**：选 **`.run/CouponApplication (loadtest)`**（关闭限流、提高 Tomcat 线程）

### 4. 访问

浏览器打开 `http://localhost:8080/`

---

## 功能概览

| 能力 | 实现 |
|------|------|
| 抢券防超发 | Redis 库存 + `decr_stock.lua` 原子扣减 |
| 幂等 | SETNX + DB 唯一索引 `(activity_id, user_id)` |
| 拼手气红包 | `skewed`（偏态，默认）/ `double_avg`（二倍均值） |
| 金额守恒 | `GET /api/red-packets/{id}/verify` |
| 削峰入库 | RabbitMQ 异步消费写 MySQL（可关） |
| 限流 | Redis 滑动窗口（userId + IP） |
| 分布式锁 | 消费端与定时任务防并发 |

---

## API 摘要

详见代码内 Controller，常用路径：

- 优惠券：`/api/activities`、`/api/activities/{id}/grab`
- 红包：`/api/red-packets`、`/api/red-packets/{id}/grab`、`/api/red-packets/{id}/verify`
- 进程内并发自检：`POST /api/probe/concurrency?stock=100&threads=500`

业务错误码：`1001` 抢完、`1002` 已领、`1006` 限流、`1007` 锁繁忙。

---

## 压测

完整说明见 **`loadtest/README.md`**。

脚本 **`loadtest/run-full-stress-test.ps1`** 会：

1. 调用本机 HTTP API 创建活动/红包  
2. **启动 Apache JMeter 5.6.3**（`jmeter.bat -n -t ... -l *.jtl`）发压  
3. 等待 MQ 落库后调用 verify / 详情接口验数  
4. 汇总写入 `loadtest/results/stress-report.txt`

**压测结果是 JMeter 真实输出，不是脚本伪造。** 可自行核对：

- JMeter 日志含 `Version 5.6.3`、`summary = 10000 in ... = 997.6/s`  
- `.jtl` 为 CSV，每行一条 HTTP 采样（时间戳、URL、响应码）  
- 报告中的 `verdict=PASS` 来自服务端 `/verify` 接口

本机最近一次结果见 `loadtest/results/stress-report.txt`。

---

## 项目结构

```
Change/
├── src/main/java/com/demo/coupon/   # 业务代码
├── src/main/resources/
│   ├── application.yml              # 主配置
│   ├── application-loadtest.yml     # 压测 profile
│   ├── application-nomq.yml         # 无 MQ profile
│   ├── lua/                         # Redis Lua 脚本
│   └── static/index.html            # 前端页
├── sql/                             # 建表与迁移
├── loadtest/                        # JMeter 脚本与压测说明
├── docs/                            # 架构与实现说明
├── .run/                            # IDEA 共享运行配置
└── pom.xml
```

**不要提交：** `target/`、`.idea/`（已在 `.gitignore`）、本机 `.jtl` / 大体积压测原始日志（可保留 `stress-report.txt` 摘要）。

---

## 文档

- `docs/ARCHITECTURE.md` — Redis Key 与数据流  
- `docs/PRODUCTION_FEATURES.md` — MQ / 限流 / 锁 / 偏态算法  
- `docs/WHY_SHORT_BUT_CORRECT.md` — 防超发原理与验证方法  
- `loadtest/README.md` — JMeter 压测步骤

---

## 配置项

```yaml
app:
  mq:
    enabled: true          # false 或 profile nomq 则同步写库
  rate-limit:
    enabled: true          # loadtest profile 下为 false
    grab:
      window-ms: 1000
      max-per-user: 20
      max-per-ip: 50
```
