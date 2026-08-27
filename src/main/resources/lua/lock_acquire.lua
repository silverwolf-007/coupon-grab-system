-- 分布式锁：SET NX PX
-- KEYS[1] = lock key
-- ARGV[1] = token
-- ARGV[2] = ttl ms
if redis.call('SET', KEYS[1], ARGV[1], 'NX', 'PX', ARGV[2]) then
  return 1
end
return 0
