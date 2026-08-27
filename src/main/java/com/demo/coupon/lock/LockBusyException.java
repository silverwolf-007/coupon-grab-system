package com.demo.coupon.lock;

public class LockBusyException extends RuntimeException {
    public LockBusyException(String message) {
        super(message);
    }
}
