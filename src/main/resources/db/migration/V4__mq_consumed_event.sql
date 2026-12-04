CREATE TABLE IF NOT EXISTS `mq_consumed_event` (
  `id` BIGINT NOT NULL AUTO_INCREMENT, `event_id` VARCHAR(100) NOT NULL,
  `event_type` VARCHAR(100) NOT NULL, `consumer_name` VARCHAR(100) NOT NULL,
  `status` VARCHAR(20) NOT NULL, `consumed_at` DATETIME NOT NULL,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_mq_event_id` (`event_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
