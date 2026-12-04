ALTER TABLE `product`
    ADD COLUMN `active` TINYINT(1) NOT NULL DEFAULT 1 AFTER `description`;

CREATE INDEX `idx_product_active_category_price`
    ON `product` (`active`, `category`, `price`);

CREATE INDEX `idx_product_active_stock`
    ON `product` (`active`, `stock`);
