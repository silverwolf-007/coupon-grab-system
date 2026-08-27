-- 原子扣减：库存 > 0 才 DECR，返回扣减后剩余；-1 表示已抢完
local stock = tonumber(redis.call('GET', KEYS[1]))
if stock == nil then
  return -2
end
if stock <= 0 then
  return -1
end
return redis.call('DECR', KEYS[1])
