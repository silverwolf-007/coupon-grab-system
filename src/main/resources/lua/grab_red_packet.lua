-- 拼手气红包：二倍均值法随机拆分，保证每份至少 1 分，最后一份取剩余全部
-- KEYS[1] = redpacket:pool:{id}  Hash: amount(剩余金额分), count(剩余个数)
-- 返回: >0 本次抢到金额(分); -1 已抢完; -2 未初始化

local remain_amount = tonumber(redis.call('HGET', KEYS[1], 'amount'))
local remain_count = tonumber(redis.call('HGET', KEYS[1], 'count'))

if remain_amount == nil or remain_count == nil then
  return -2
end
if remain_count <= 0 or remain_amount <= 0 then
  return -1
end

local grab_amount
if remain_count == 1 then
  grab_amount = remain_amount
else
  local max = math.floor(remain_amount / remain_count * 2)
  if max < 1 then
    max = 1
  end
  local t = redis.call('TIME')
  math.randomseed(tonumber(t[1]) * 1000000 + tonumber(t[2]))
  grab_amount = math.random(1, max)
  local reserve = remain_count - 1
  if grab_amount > remain_amount - reserve then
    grab_amount = remain_amount - reserve
  end
  if grab_amount < 1 then
    grab_amount = 1
  end
end

redis.call('HSET', KEYS[1], 'amount', remain_amount - grab_amount, 'count', remain_count - 1)
return grab_amount
