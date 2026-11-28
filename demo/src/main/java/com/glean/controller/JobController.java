package com.glean.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.JobResponse;
import com.glean.service.JobService;

/** 异步任务查询（api-spec §5.9）：只查本人，不存在 → GLEAN-2006，他人 → GLEAN-1006。 */
@RestController
@RequestMapping("/api/jobs")
public class JobController {

    private final JobService jobService;

    public JobController(JobService jobService) {
        this.jobService = jobService;
    }

    @GetMapping("/{id}")
    public JobResponse get(@PathVariable Long id) {
        return jobService.get(CurrentUser.id(), id);
    }
}
