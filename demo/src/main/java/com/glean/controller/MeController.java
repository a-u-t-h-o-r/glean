package com.glean.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.MeStatsResponse;
import com.glean.service.MeStatsService;

/**
 * 当前用户的自助端点（api-spec v1.29 §5.9）。
 *
 * <p>与 `/api/auth/me` 区分：那里是身份信息，这里是一次聚合的统计卡（六组）。
 * 不建缓存表，空账号也返回全零对象而不是 404。</p>
 */
@RestController
@RequestMapping("/api/me")
public class MeController {

    private final MeStatsService meStatsService;

    public MeController(MeStatsService meStatsService) {
        this.meStatsService = meStatsService;
    }

    @GetMapping("/stats")
    public MeStatsResponse stats() {
        return meStatsService.stats(CurrentUser.id());
    }
}
