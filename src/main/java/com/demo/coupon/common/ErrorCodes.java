package com.demo.coupon.common;

/** 业务错误码，方便压测与前端区分失败原因 */
public final class ErrorCodes {
    public static final int SOLD_OUT = 1001;
    public static final int ALREADY_GRABBED = 1002;
    public static final int NOT_STARTED = 1003;
    public static final int ENDED = 1004;
    public static final int ACTIVITY_MISSING = 1005;
    public static final int RATE_LIMITED = 1006;
    public static final int LOCK_BUSY = 1007;
    public static final int BAD_REQUEST = 1400;
    public static final int SERVER = 1500;

    private ErrorCodes() {
    }
}
