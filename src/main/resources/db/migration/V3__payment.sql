CREATE TABLE IF NOT EXISTS `payment_order` (
  `id` BIGINT NOT NULL AUTO_INCREMENT, `payment_no` VARCHAR(50) NOT NULL,
  `order_no` VARCHAR(50) NOT NULL, `user_id` BIGINT NOT NULL,
  `amount` DECIMAL(10,2) NOT NULL, `status` VARCHAR(20) NOT NULL DEFAULT '待支付',
  `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP, `paid_at` DATETIME NULL,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_payment_no` (`payment_no`),
  UNIQUE KEY `uk_payment_order` (`order_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
