$base = "http://127.0.0.1:8080"
$headers = @{ "X-User-Id" = "10001"; "Content-Type" = "application/json" }

Write-Host "=== 1. 首页 ==="
$r = Invoke-WebRequest -Uri $base -UseBasicParsing
Write-Host "HTTP $($r.StatusCode)"

Write-Host "=== 2. 活动列表 ==="
$list = Invoke-RestMethod -Uri "$base/api/activities"
Write-Host "code=$($list.code)"

Write-Host "=== 3. 并发自检 ==="
$probe = Invoke-RestMethod -Method Post -Uri "$base/api/probe/concurrency?stock=50&threads=100"
Write-Host "verdict=$($probe.data.verdict) noOversell=$($probe.data.noOversell) dbCount=$($probe.data.dbCouponCount)"

Write-Host "=== 4. 创建偏态红包 ==="
$now = Get-Date
$rpBody = @{
    name = "verify-skewed"
    totalAmount = 10000
    totalCount = 10
    algorithm = "skewed"
    startTime = $now.AddMinutes(-1).ToString("yyyy-MM-ddTHH:mm:ss")
    endTime = $now.AddDays(7).ToString("yyyy-MM-ddTHH:mm:ss")
} | ConvertTo-Json
$rp = Invoke-RestMethod -Method Post -Uri "$base/api/red-packets" -Headers $headers -Body $rpBody
Write-Host "红包ID=$($rp.data.id) code=$($rp.code)"

Write-Host "=== 5. 抢红包 5 人 ==="
for ($u = 10001; $u -le 10005; $u++) {
    $h = @{ "X-User-Id" = "$u"; "Content-Type" = "application/json" }
    $g = Invoke-RestMethod -Method Post -Uri "$base/api/red-packets/$($rp.data.id)/grab" -Headers $h -Body "{`"userId`":$u}"
    Write-Host "user $u amount=$($g.data.amount) mode=$($g.data.persistMode) code=$($g.code)"
}
Start-Sleep -Seconds 2

Write-Host "=== 6. verify ==="
$v = Invoke-RestMethod -Uri "$base/api/red-packets/$($rp.data.id)/verify"
Write-Host "verdict=$($v.data.verdict) amountOk=$($v.data.amountConsistent)"

Write-Host "=== 7. 抢券 ==="
$cpBody = @{
    name = "verify-coupon"
    totalStock = 20
    amount = 1000
    limitPerUser = 1
    startTime = $now.AddMinutes(-1).ToString("yyyy-MM-ddTHH:mm:ss")
    endTime = $now.AddDays(7).ToString("yyyy-MM-ddTHH:mm:ss")
    expireAt = $now.AddDays(30).ToString("yyyy-MM-ddTHH:mm:ss")
} | ConvertTo-Json
$act = Invoke-RestMethod -Method Post -Uri "$base/api/activities" -Headers $headers -Body $cpBody
$g2 = Invoke-RestMethod -Method Post -Uri "$base/api/activities/$($act.data.id)/grab" -Headers $headers -Body '{"userId":10001}'
Write-Host "抢券 amount=$($g2.data.amount) mode=$($g2.data.persistMode) code=$($g2.code)"
$dup = Invoke-RestMethod -Method Post -Uri "$base/api/activities/$($act.data.id)/grab" -Headers $headers -Body '{"userId":10001}'
Write-Host "重复抢 code=$($dup.code) msg=$($dup.message)"

Write-Host "=== DONE ==="
