本目录存放压测输出。

## 已纳入版本库

- `stress-report.txt` — 三轮压测文字摘要（2026-08-26 本机 JMeter 5.6.3 实测）

## 本地生成、默认不提交 Git

运行 `run-full-stress-test.ps1` 后会生成：

| 文件 | 说明 |
|------|------|
| `stress-r*.jtl` | JMeter 原始采样 CSV（体积大，可证明每条 HTTP 请求） |
| `stress-r*.log` | JMeter 运行日志（含 `Version 5.6.3`、`summary = .../s`） |
| `r*-create.json` | 创建活动/红包时 API 返回 |

这些文件在 `.gitignore` 中已排除；需要向他人展示时可单独打包 `.jtl` 的前 20 行 + 对应 `.log` 末尾 summary 行。
