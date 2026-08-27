USE coupon_grab;

ALTER TABLE red_packet
  ADD COLUMN algorithm VARCHAR(16) NOT NULL DEFAULT 'skewed'
  COMMENT 'double_avg | skewed'
  AFTER status;
