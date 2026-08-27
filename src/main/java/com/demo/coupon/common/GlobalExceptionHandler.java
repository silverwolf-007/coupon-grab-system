package com.demo.coupon.common;

import com.demo.coupon.lock.LockBusyException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ApiResult<Void> handleBiz(BizException e) {
        return ApiResult.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(LockBusyException.class)
    public ApiResult<Void> handleLockBusy(LockBusyException e) {
        return ApiResult.fail(ErrorCodes.LOCK_BUSY, e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResult<Void> handleValid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().isEmpty()
                ? "参数错误"
                : e.getBindingResult().getFieldErrors().get(0).getDefaultMessage();
        return ApiResult.fail(ErrorCodes.BAD_REQUEST, msg);
    }

    @ExceptionHandler(Exception.class)
    public ApiResult<Void> handleOther(Exception e) {
        e.printStackTrace();
        return ApiResult.fail(ErrorCodes.SERVER, "服务器异常: " + e.getMessage());
    }
}
