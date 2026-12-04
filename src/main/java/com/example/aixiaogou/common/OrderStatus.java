package com.example.aixiaogou.common;

/** 订单状态的唯一业务词汇；数据库继续保存中文值以兼容现有数据。 */
public enum OrderStatus {
    PENDING_PAYMENT("待支付"), PENDING_SHIPMENT("待发货"), SHIPPED("已发货"),
    COMPLETED("已完成"), CANCELLED("已取消");
    private final String value;
    OrderStatus(String value) { this.value = value; }
    public String value() { return value; }
}
