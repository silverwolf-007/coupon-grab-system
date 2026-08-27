CREATE DATABASE IF NOT EXISTS coupon_grab DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE coupon_grab;

DROP TABLE IF EXISTS user_coupon;
DROP TABLE IF EXISTS activity;

CREATE TABLE activity (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  name          VARCHAR(64)  NOT NULL,
  total_stock   INT          NOT NULL,
  remain_stock  INT          NOT NULL,
  amount        INT          NOT NULL COMMENT '固定面额，单位分',
  limit_per_user INT         NOT NULL DEFAULT 1,
  start_time    DATETIME     NOT NULL,
  end_time      DATETIME     NOT NULL,
  expire_at     DATETIME     NOT NULL COMMENT '券过期时间',
  status        VARCHAR(16)  NOT NULL DEFAULT 'ONLINE',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE user_coupon (
  id           BIGINT PRIMARY KEY AUTO_INCREMENT,
  activity_id  BIGINT       NOT NULL,
  user_id      BIGINT       NOT NULL,
  amount       INT          NOT NULL,
  status       VARCHAR(16)  NOT NULL DEFAULT 'UNUSED',
  grabbed_at   DATETIME     NOT NULL,
  expire_at    DATETIME     NOT NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_activity_user (activity_id, user_id),
  KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE red_packet (
  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  name           VARCHAR(64)  NOT NULL,
  total_amount   BIGINT       NOT NULL COMMENT '总金额，单位分',
  remain_amount  BIGINT       NOT NULL COMMENT '剩余金额，单位分',
  total_count    INT          NOT NULL COMMENT '红包个数',
  remain_count   INT          NOT NULL COMMENT '剩余个数',
  start_time     DATETIME     NOT NULL,
  end_time       DATETIME     NOT NULL,
  status         VARCHAR(16)  NOT NULL DEFAULT 'ONLINE',
  algorithm      VARCHAR(16)  NOT NULL DEFAULT 'skewed' COMMENT 'double_avg | skewed',
  created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE user_red_packet (
  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  red_packet_id  BIGINT       NOT NULL,
  user_id        BIGINT       NOT NULL,
  amount         BIGINT       NOT NULL COMMENT '抢到金额，单位分',
  grabbed_at     DATETIME     NOT NULL,
  created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_packet_user (red_packet_id, user_id),
  KEY idx_user (user_id),
  KEY idx_packet (red_packet_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
