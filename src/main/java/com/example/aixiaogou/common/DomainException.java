package com.example.aixiaogou.common;

/** 面向业务和 AI Tool 的可读异常。 */
public class DomainException extends IllegalArgumentException {

    private final int status;

    public DomainException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
