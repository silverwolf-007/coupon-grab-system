package com.demo.coupon.web;

import com.demo.coupon.common.ApiResult;
import com.demo.coupon.common.BizException;
import com.demo.coupon.common.ErrorCodes;
import com.demo.coupon.dto.CreateActivityRequest;
import com.demo.coupon.dto.GrabRequest;
import com.demo.coupon.entity.Activity;
import com.demo.coupon.dto.GrabResult;
import com.demo.coupon.entity.UserCoupon;
import com.demo.coupon.service.CouponService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class CouponController {

    private final CouponService couponService;

    public CouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping("/activities")
    public ApiResult<List<Activity>> listActivities() {
        return ApiResult.ok(couponService.listAllActivities());
    }

    @PostMapping("/activities")
    public ApiResult<Activity> create(@Valid @RequestBody CreateActivityRequest req) {
        return ApiResult.ok(couponService.createActivity(req));
    }

    @GetMapping("/activities/{id}")
    public ApiResult<Map<String, Object>> detail(@PathVariable long id) {
        return ApiResult.ok(couponService.getActivity(id));
    }

    @PostMapping("/activities/{id}/grab")
    public ApiResult<GrabResult> grab(@PathVariable long id,
                                      @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
                                      @RequestBody(required = false) GrabRequest body) {
        Long userId = headerUserId;
        if (userId == null && body != null) {
            userId = body.getUserId();
        }
        if (userId == null) {
            throw new BizException(ErrorCodes.BAD_REQUEST, "请通过 Header X-User-Id 或 Body.userId 传入用户");
        }
        return ApiResult.ok(couponService.grab(id, userId));
    }

    @GetMapping("/activities/{id}/records")
    public ApiResult<List<UserCoupon>> activityRecords(@PathVariable long id) {
        return ApiResult.ok(couponService.listByActivity(id));
    }

    @DeleteMapping("/activities/{id}")
    public ApiResult<Void> deleteActivity(@PathVariable long id) {
        couponService.deleteActivity(id);
        return ApiResult.ok(null);
    }

    @GetMapping("/users/{userId}/coupons")
    public ApiResult<List<UserCoupon>> myCoupons(@PathVariable long userId) {
        return ApiResult.ok(couponService.listCoupons(userId));
    }
}
