package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.glean.common.web.SseRegistry;

/**
 * A126 自查的回归护栏：并发闸门（单用户同时一个求解流）必须能被正确释放。
 *
 * <p>背景：`SseRegistry` 里 `emitters`（心跳集合）与 `solving`（闸门）是两张表。
 * 追问端点早期只调了 `unregister(...)`、没调 `releaseSolve(...)`，
 * 导致该用户**永久** 429 `GLEAN-3003`（直到进程重启）——这类缺陷不会报错，只会让用户「点了没反应」。
 * 本测试锁住三条不变量：占位成功、重复占位失败、释放后可再次占位。</p>
 */
class SseGateTest {

    @Test
    void acquireSucceedsThenBlocksUntilReleased() {
        SseRegistry registry = new SseRegistry();
        long userId = 42L;

        assertTrue(registry.tryAcquireSolve(userId), "首次占位应成功");
        assertFalse(registry.tryAcquireSolve(userId), "已有求解在跑时第二次占位必须失败（调用方抛 GLEAN-3003）");

        registry.releaseSolve(userId);
        assertTrue(registry.tryAcquireSolve(userId), "释放后必须能再次占位");
        registry.releaseSolve(userId);
    }

    @Test
    void unregisterAloneDoesNotReleaseGate() {
        SseRegistry registry = new SseRegistry();
        long userId = 7L;
        SseEmitter emitter = new SseEmitter(1_000L);

        assertTrue(registry.tryAcquireSolve(userId));
        registry.register(userId, emitter);
        registry.unregister(userId, emitter);

        // 这就是那个缺陷的形状：只 unregister 不 releaseSolve → 闸门仍被占
        assertFalse(registry.tryAcquireSolve(userId),
                "只 unregister 不会释放闸门，故服务层必须显式 releaseSolve（FollowupService 已对齐 SolveService）");

        registry.releaseSolve(userId);
        assertTrue(registry.tryAcquireSolve(userId));
        registry.releaseSolve(userId);
    }

    @Test
    void gateIsPerUser() {
        SseRegistry registry = new SseRegistry();
        assertTrue(registry.tryAcquireSolve(1L));
        assertTrue(registry.tryAcquireSolve(2L), "闸门按 userId 隔离，其他用户不受影响");
        registry.releaseSolve(1L);
        registry.releaseSolve(2L);
    }
}
