package com.glean.common.web;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 注册表（backend-guide §11）：心跳统一由一个 @Scheduled 扫描发送 `: ping`；
 * 同时承担「单用户同时只有一个求解流」的并发闸门。
 */
@Component
public class SseRegistry {

    private static final Logger log = LoggerFactory.getLogger(SseRegistry.class);

    private final ConcurrentHashMap<Long, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Boolean> solving = new ConcurrentHashMap<>();

    public void register(Long userId, SseEmitter emitter) {
        emitters.computeIfAbsent(userId, key -> ConcurrentHashMap.newKeySet()).add(emitter);
    }

    public void unregister(Long userId, SseEmitter emitter) {
        Set<SseEmitter> set = emitters.get(userId);
        if (set != null) {
            set.remove(emitter);
            if (set.isEmpty()) {
                emitters.remove(userId, set);
            }
        }
    }

    /** 占位成功返回 true；已有求解返回 false（调用方抛 GLEAN-3003）。 */
    public boolean tryAcquireSolve(Long userId) {
        return solving.putIfAbsent(userId, Boolean.TRUE) == null;
    }

    public void releaseSolve(Long userId) {
        solving.remove(userId);
    }

    @Scheduled(fixedDelay = 15_000)
    public void heartbeat() {
        emitters.forEach((userId, set) -> {
            for (SseEmitter emitter : set) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException e) {
                    log.debug("心跳失败，移除 emitter userId={}", userId);
                    set.remove(emitter);
                    emitter.complete();
                }
            }
        });
    }
}
