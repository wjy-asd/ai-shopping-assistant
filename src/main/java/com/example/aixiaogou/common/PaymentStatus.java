package com.example.aixiaogou.common;

public enum PaymentStatus {
    PENDING("待支付"), SUCCESS("已支付"), FAILED("支付失败"), CANCELLED("已取消");
    private final String value;
    PaymentStatus(String value) { this.value = value; }
    public String value() { return value; }
}
