package com.demo.coupon.web;

import com.demo.coupon.common.ApiResult;
import com.demo.coupon.common.BizException;
import com.demo.coupon.common.ErrorCodes;
import com.demo.coupon.dto.CreateRedPacketRequest;
import com.demo.coupon.dto.GrabRequest;
import com.demo.coupon.entity.RedPacket;
import com.demo.coupon.dto.GrabResult;
import com.demo.coupon.entity.UserRedPacket;
import com.demo.coupon.service.RedPacketService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/red-packets")
public class RedPacketController {

    private final RedPacketService redPacketService;

    public RedPacketController(RedPacketService redPacketService) {
        this.redPacketService = redPacketService;
    }

    @GetMapping
    public ApiResult<List<RedPacket>> listAll() {
        return ApiResult.ok(redPacketService.listAll());
    }

    @PostMapping
    public ApiResult<RedPacket> create(@Valid @RequestBody CreateRedPacketRequest req) {
        return ApiResult.ok(redPacketService.create(req));
    }

    @GetMapping("/{id}")
    public ApiResult<Map<String, Object>> detail(@PathVariable long id) {
        return ApiResult.ok(redPacketService.getDetail(id));
    }

    @PostMapping("/{id}/grab")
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
        return ApiResult.ok(redPacketService.grab(id, userId));
    }

    @GetMapping("/{id}/verify")
    public ApiResult<Map<String, Object>> verify(@PathVariable long id) {
        return ApiResult.ok(redPacketService.verify(id));
    }

    @GetMapping("/{id}/records")
    public ApiResult<List<UserRedPacket>> packetRecords(@PathVariable long id) {
        return ApiResult.ok(redPacketService.listByRedPacket(id));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        redPacketService.delete(id);
        return ApiResult.ok(null);
    }

    @GetMapping("/users/{userId}/records")
    public ApiResult<List<UserRedPacket>> myRecords(@PathVariable long userId) {
        return ApiResult.ok(redPacketService.listByUser(userId));
    }
}
