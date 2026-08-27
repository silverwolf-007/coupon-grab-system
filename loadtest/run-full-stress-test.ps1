$ErrorActionPreference = "Continue"

# 修改为本机 JMeter 安装路径
$Jmeter = "D:\apache-jmeter-5.6.3\apache-jmeter-5.6.3\apache-jmeter-5.6.3\bin\jmeter.bat"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$Api = "http://127.0.0.1:8080"
$Results = Join-Path $ScriptDir "results"
$Out = Join-Path $Results "stress-report.txt"

if (-not (Test-Path $Results)) { New-Item -ItemType Directory -Path $Results | Out-Null }

function Write-Report($msg) {
    Add-Content -Path $Out -Value $msg -Encoding UTF8
    Write-Host $msg
}

function Get-JsonId($file) {
    $j = Get-Content $file -Raw | ConvertFrom-Json
    return [string]$j.data.id
}

function Run-Jmeter($jmx, $jtl, $log, $props) {
    $args = @("-n", "-t", $jmx, "-l", $jtl, "-j", $log)
    foreach ($k in $props.Keys) { $args += "-J$k=$($props[$k])" }
    & $Jmeter @args
}

function Analyze-Jtl($path, $label) {
    if (-not (Test-Path $path)) { return "$label : missing" }
    $lines = Get-Content $path | Select-Object -Skip 1
    $n = $lines.Count
    $times = @()
    $ok = 0; $fail = 0
    foreach ($line in $lines) {
        $p = $line -split ','
        if ($p.Count -lt 8) { continue }
        $times += [int]$p[1]
        if ($p[7] -eq 'true') { $ok++ } else { $fail++ }
    }
    $avg = if ($times.Count) { [math]::Round(($times | Measure-Object -Average).Average, 1) } else { 0 }
    $max = if ($times.Count) { ($times | Measure-Object -Maximum).Maximum } else { 0 }
    return "$label samples=$n httpOk=$ok httpFail=$fail avgMs=$avg maxMs=$max"
}

"" | Set-Content $Out -Encoding UTF8
Write-Report "========================================"
Write-Report " STRESS TEST REPORT $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"
Write-Report "========================================"

try {
    $r = Invoke-WebRequest -Uri "$Api/" -UseBasicParsing -TimeoutSec 5
    Write-Report "[OK] backend HTTP $($r.StatusCode)"
} catch {
    Write-Report "[FAIL] backend not running on 8080 (use loadtest profile)"
    exit 1
}

Write-Report ""
Write-Report "=== R1: 500 threads, stock=200 ==="
$r1Body = '{"name":"stress-r1","totalStock":200,"amount":100,"limitPerUser":1,"startTime":"2026-08-24T00:00:00","endTime":"2026-12-31T23:59:59","expireAt":"2026-12-31T23:59:59"}'
Invoke-RestMethod -Method Post -Uri "$Api/api/activities" -ContentType "application/json" -Body $r1Body | ConvertTo-Json | Set-Content (Join-Path $Results "r1-create.json")
$r1Id = Get-JsonId (Join-Path $Results "r1-create.json")
Write-Report "R1 activityId=$r1Id"
Write-Host "[R1] JMeter 500 threads..."
Run-Jmeter (Join-Path $ScriptDir "stress-coupon.jmx") (Join-Path $Results "stress-r1.jtl") (Join-Path $Results "stress-r1.log") @{ threads=500; ramp=2; activityId=$r1Id; userIdBase=10000 }
Write-Host "[R1] wait MQ 20s..."
Start-Sleep 20
(Invoke-RestMethod "$Api/api/activities/$r1Id") | ConvertTo-Json -Compress | Write-Report $_

Write-Report ""
Write-Report "=== R2: 2000 threads, red packet 1000 ==="
$r2Body = '{"name":"stress-r2","totalAmount":100000,"totalCount":1000,"algorithm":"skewed","startTime":"2026-08-24T00:00:00","endTime":"2026-12-31T23:59:59"}'
Invoke-RestMethod -Method Post -Uri "$Api/api/red-packets" -ContentType "application/json" -Body $r2Body | ConvertTo-Json | Set-Content (Join-Path $Results "r2-create.json")
$r2Id = Get-JsonId (Join-Path $Results "r2-create.json")
Write-Report "R2 redPacketId=$r2Id"
Write-Host "[R2] JMeter 2000 threads..."
Run-Jmeter (Join-Path $ScriptDir "stress-redpacket.jmx") (Join-Path $Results "stress-r2.jtl") (Join-Path $Results "stress-r2.log") @{ threads=2000; ramp=5; redPacketId=$r2Id; userIdBase=20000 }
Write-Host "[R2] wait MQ 30s..."
Start-Sleep 30
(Invoke-RestMethod "$Api/api/red-packets/$r2Id/verify") | ConvertTo-Json -Compress | Write-Report $_

Write-Report ""
Write-Report "=== R3: 10000 threads, stock=500 ==="
$r3Body = '{"name":"stress-r3","totalStock":500,"amount":100,"limitPerUser":1,"startTime":"2026-08-24T00:00:00","endTime":"2026-12-31T23:59:59","expireAt":"2026-12-31T23:59:59"}'
Invoke-RestMethod -Method Post -Uri "$Api/api/activities" -ContentType "application/json" -Body $r3Body | ConvertTo-Json | Set-Content (Join-Path $Results "r3-create.json")
$r3Id = Get-JsonId (Join-Path $Results "r3-create.json")
Write-Report "R3 activityId=$r3Id"
Write-Host "[R3] JMeter 10000 threads (约 1-3 分钟)..."
Run-Jmeter (Join-Path $ScriptDir "stress-coupon.jmx") (Join-Path $Results "stress-r3.jtl") (Join-Path $Results "stress-r3.log") @{ threads=10000; ramp=10; activityId=$r3Id; userIdBase=30000 }
Write-Host "[R3] wait MQ 45s..."
Start-Sleep 45
(Invoke-RestMethod "$Api/api/activities/$r3Id") | ConvertTo-Json -Compress | Write-Report $_

Write-Report ""
Write-Report "=== JTL Stats ==="
Write-Report (Analyze-Jtl (Join-Path $Results "stress-r1.jtl") "R1")
Write-Report (Analyze-Jtl (Join-Path $Results "stress-r2.jtl") "R2")
Write-Report (Analyze-Jtl (Join-Path $Results "stress-r3.jtl") "R3")
Write-Report ""
Write-Report "DONE $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')"

Write-Host ""
Write-Host "Report: $Out"
Write-Host "Raw JTL/log in: $Results"
