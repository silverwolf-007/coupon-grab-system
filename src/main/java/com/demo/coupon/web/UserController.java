package com.demo.coupon.web;

import com.demo.coupon.common.ApiResult;
import com.demo.coupon.service.UserQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserQueryService userQueryService;

    public UserController(UserQueryService userQueryService) {
        this.userQueryService = userQueryService;
    }

    @GetMapping("/search")
    public ApiResult<List<Long>> search(@RequestParam(required = false, defaultValue = "") String keyword) {
        return ApiResult.ok(userQueryService.search(keyword));
    }
}
