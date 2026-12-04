CREATE TABLE IF NOT EXISTS `ai_tool_audit` (
  `id` BIGINT NOT NULL AUTO_INCREMENT, `trace_id` VARCHAR(100) NULL,
  `user_id` BIGINT NULL, `memory_id` VARCHAR(200) NULL,
  `tool_name` VARCHAR(100) NOT NULL, `input_summary` VARCHAR(1000) NULL,
  `result_summary` VARCHAR(1000) NULL, `success` TINYINT(1) NOT NULL,
  `duration_ms` BIGINT NOT NULL, `created_at` DATETIME NOT NULL,
  PRIMARY KEY (`id`), KEY `idx_ai_tool_audit_trace` (`trace_id`),
  KEY `idx_ai_tool_audit_user_time` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
