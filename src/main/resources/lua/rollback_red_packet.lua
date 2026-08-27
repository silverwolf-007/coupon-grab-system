-- 回滚一次抢红包：把金额和个数加回池子
-- KEYS[1] = pool hash, ARGV[1] = 金额(分)
redis.call('HINCRBY', KEYS[1], 'amount', tonumber(ARGV[1]))
redis.call('HINCRBY', KEYS[1], 'count', 1)
return 1
