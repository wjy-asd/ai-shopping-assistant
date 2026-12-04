CREATE TABLE IF NOT EXISTS `checkout_idempotency` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `idempotency_key` VARCHAR(100) NOT NULL,
  `order_no` VARCHAR(50) NULL,
  `total_amount` DECIMAL(10,2) NULL,
  `payment_no` VARCHAR(50) NULL,
  `created_at` DATETIME NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_checkout_user_key` (`user_id`, `idempotency_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
