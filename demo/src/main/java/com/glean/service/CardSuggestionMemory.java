package com.glean.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * A120（api-spec v1.29 §3.11）：`card.origin` 的 {@code SUGGEST} 判定依据。
 *
 * <p>契约里 `POST /api/cards/suggest` 只给建议、不落库，采纳动作仍是 `POST /api/cards`，
 * 因此「采纳建议」与「从沉淀手动建卡」在请求体上无法区分。这里由服务端记下最近一次建议的指纹
 * （知识点 + 沉淀集合），随后同指纹的建卡请求首次命中即判 {@code SUGGEST}，命中一次即消费掉。
 * 只存内存、30 分钟过期：不新增表/字段，也不让前端传 origin（服务端写、前端只读）。</p>
 */
@Component
public class CardSuggestionMemory {

    private static final Duration TTL = Duration.ofMinutes(30);

    private final Map<Long, List<Entry>> byUser = new ConcurrentHashMap<>();

    private record Entry(String signature, Instant createdAt) {
    }

    /** 记录一次建议（同一用户只保留最近 8 条）。 */
    public void remember(Long userId, Long knowledgePointId, List<Long> sedimentIds) {
        String signature = signature(knowledgePointId, sedimentIds);
        List<Entry> entries = byUser.computeIfAbsent(userId, key -> Collections.synchronizedList(new ArrayList<>()));
        synchronized (entries) {
            entries.removeIf(entry -> entry.createdAt().isBefore(Instant.now().minus(TTL)));
            entries.add(new Entry(signature, Instant.now()));
            while (entries.size() > 8) {
                entries.remove(0);
            }
        }
    }

    /** 建卡时调用：命中则消费该建议并返回 true。 */
    public boolean consume(Long userId, Long knowledgePointId, List<Long> sedimentIds) {
        List<Entry> entries = byUser.get(userId);
        if (entries == null) {
            return false;
        }
        String signature = signature(knowledgePointId, sedimentIds);
        synchronized (entries) {
            Instant deadline = Instant.now().minus(TTL);
            entries.removeIf(entry -> entry.createdAt().isBefore(deadline));
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).signature().equals(signature)) {
                    entries.remove(i);
                    return true;
                }
            }
        }
        return false;
    }

    private static String signature(Long knowledgePointId, List<Long> sedimentIds) {
        Set<Long> ids = new LinkedHashSet<>();
        if (sedimentIds != null) {
            List<Long> sorted = new ArrayList<>(sedimentIds);
            Collections.sort(sorted);
            ids.addAll(sorted);
        }
        return (knowledgePointId == null ? "null" : knowledgePointId.toString()) + ":" + ids;
    }
}
