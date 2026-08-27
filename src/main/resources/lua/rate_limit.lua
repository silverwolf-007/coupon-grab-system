-- 滑动窗口限流（ZSET）
-- KEYS[1] = ratelimit key
-- ARGV[1] = window ms
-- ARGV[2] = max count
-- ARGV[3] = now ms
-- ARGV[4] = member suffix
local window = tonumber(ARGV[1])
local limit = tonumber(ARGV[2])
local now = tonumber(ARGV[3])
local member = ARGV[4]
redis.call('ZREMRANGEBYSCORE', KEYS[1], 0, now - window)
local count = redis.call('ZCARD', KEYS[1])
if count >= limit then
  return 0
end
redis.call('ZADD', KEYS[1], now, member)
redis.call('PEXPIRE', KEYS[1], window)
return 1
