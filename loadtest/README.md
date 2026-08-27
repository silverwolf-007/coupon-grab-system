# 压测说明

## 前提

1. 后端已启动，压测请用 **profile `loadtest`**（关闭限流，见 `.run/CouponApplication (loadtest)`）
2. MySQL、Redis、RabbitMQ 均已运行
3. 本机已安装 **Apache JMeter 5.6.3**，并知道 `jmeter.bat` 路径

---

## 一键三轮压测（推荐）

编辑 `run-full-stress-test.ps1` 顶部 `$Jmeter` 为你的 JMeter 路径，然后：

```powershell
cd loadtest
powershell -ExecutionPolicy Bypass -File .\run-full-stress-test.ps1
```

脚本流程（**每一步都是真实 HTTP + 真实 JMeter，不会硬编码“成功”**）：

| 步骤 | 做什么 |
|------|--------|
| 1 | `Invoke-WebRequest` 检查 `http://127.0.0.1:8080/` |
| 2 | `POST /api/activities` 或 `/api/red-packets` 创建测试数据 |
| 3 | `& jmeter.bat -n -t stress-*.jmx -l results/*.jtl -j results/*.log -Jthreads=...` |
| 4 | 等待 MQ 消费落库 |
| 5 | `GET` 活动详情或 `/verify` 校验库存与金额守恒 |
| 6 | 解析 `.jtl` CSV 统计 httpOk/httpFail |

### 三轮配置

| 轮次 | 场景 | 线程 | 库存/红包 |
|------|------|------|-----------|
| R1 | 抢券 | 500 | 库存 200 |
| R2 | 偏态红包 | 2000 | 1000 个 / 100000 分 |
| R3 | 抢券 | 10000 | 库存 500 |

---

## 如何证明是 JMeter 真跑出来的？

1. **看 JMeter 进程**：压测时任务管理器会出现 `java` 进程，命令行含 `ApacheJMeter.jar`
2. **看 `.log`**（默认在 `loadtest/results/`，体积大未入库）：  
   `Version 5.6.3`、`summary = 10000 in 00:00:10 = 997.6/s`
3. **看 `.jtl`**：标准 JMeter CSV，首行表头 `timeStamp,elapsed,label,responseCode,...`，每行对应一次 HTTP 采样，含真实 URL 如 `/api/activities/10/grab`
4. **看服务端校验**：R2 的 `verdict=PASS` 来自 `GET /api/red-packets/{id}/verify`，不是脚本写死的字符串
5. **自己删 `.jtl` 重跑**：若后端未启动，脚本会在第 1 步失败退出，不会生成“假成功”报告

仓库内仅保留摘要 `results/stress-report.txt`（2026-08-26 本机实测）。

---

## 手动 JMeter

| 文件 | 用途 |
|------|------|
| `coupon-grab.jmx` | 单活动抢券（GUI 调线程数） |
| `red-packet-grab.jmx` | 单红包抢兑 |
| `stress-coupon.jmx` | 命令行压测抢券（`-JactivityId` `-Jthreads`） |
| `stress-redpacket.jmx` | 命令行压测红包（`-JredPacketId` `-Jthreads`） |
| `users.csv` | CSV 用户 ID 样例 |

命令行示例：

```bat
jmeter.bat -n -t stress-coupon.jmx -l results/out.jtl -JactivityId=1 -Jthreads=500 -Jramp=2 -JuserIdBase=10000
```

---

## 验数 SQL

```sql
-- 抢券：成功记录数不超过库存
SELECT COUNT(*) FROM user_coupon WHERE activity_id = ?;

-- 同一用户不应重复
SELECT user_id, COUNT(*) c FROM user_coupon WHERE activity_id = ? GROUP BY user_id HAVING c > 1;

-- 红包：已发金额
SELECT SUM(amount) FROM user_red_packet WHERE red_packet_id = ?;
```

或使用 HTTP：`GET /api/red-packets/{id}/verify`

---

## JDK 与 WARN

JMeter 与本项目均可在 JDK 25 运行。控制台可能出现 `sun.misc.Unsafe` 等 WARN，来自 Netty/XStream 等依赖，**不影响压测结果**。推荐压测机使用 **JDK 17** 以减少 WARN。
