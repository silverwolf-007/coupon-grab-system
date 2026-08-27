-- 偏态拼手气红包（更接近微信：早期更容易出大包，金额分布上偏）
-- KEYS[1] = redpacket:pool:{id}
-- Hash: amount, count, total_count
-- 返回: >0 金额(分); -1 抢完; -2 未初始化

local remain_amount = tonumber(redis.call('HGET', KEYS[1], 'amount'))
local remain_count = tonumber(redis.call('HGET', KEYS[1], 'count'))
local total_count = tonumber(redis.call('HGET', KEYS[1], 'total_count'))

if remain_amount == nil or remain_count == nil then
  return -2
end
if total_count == nil or total_count <= 0 then
  total_count = remain_count
end
if remain_count <= 0 or remain_amount <= 0 then
  return -1
end

local grab_amount
if remain_count == 1 then
  grab_amount = remain_amount
else
  local progress = remain_count / total_count
  if progress > 1 then
    progress = 1
  end
  -- 剩余越多 multiplier 越大，早期更容易拆出大包
  local multiplier = 2 + math.floor(progress * 5)
  local max = math.floor(remain_amount / remain_count * multiplier)
  if max < 1 then
    max = 1
  end
  local reserve = remain_count - 1
  if max > remain_amount - reserve then
    max = remain_amount - reserve
  end

  local t = redis.call('TIME')
  math.randomseed(tonumber(t[1]) * 1000000 + tonumber(t[2]) + remain_count)
  local r = math.random()
  -- sqrt 偏向上界：更容易出现较大金额
  grab_amount = math.floor(max * math.sqrt(r))
  if grab_amount < 1 then
    grab_amount = 1
  end
  if grab_amount > max then
    grab_amount = max
  end
  if grab_amount > remain_amount - reserve then
    grab_amount = remain_amount - reserve
  end
end

redis.call('HSET', KEYS[1], 'amount', remain_amount - grab_amount, 'count', remain_count - 1)
return grab_amount
