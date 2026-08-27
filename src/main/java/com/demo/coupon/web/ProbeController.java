package com.demo.coupon.web;

import com.demo.coupon.common.ApiResult;
import com.demo.coupon.service.ConcurrencyProbeService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/probe")
public class ProbeController {

    private final ConcurrencyProbeService probeService;

    public ProbeController(ConcurrencyProbeService probeService) {
        this.probeService = probeService;
    }

    /**
     * 本机并发自检。例：POST /api/probe/concurrency?stock=100&threads=500
     * 看返回 noOversell / verdict。
     */
    @PostMapping("/concurrency")
    public ApiResult<Map<String, Object>> concurrency(
            @RequestParam(defaultValue = "100") int stock,
            @RequestParam(defaultValue = "500") int threads) throws InterruptedException {
        return ApiResult.ok(probeService.runProbe(stock, threads));
    }
}
