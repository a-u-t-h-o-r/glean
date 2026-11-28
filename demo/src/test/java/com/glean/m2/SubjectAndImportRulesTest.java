package com.glean.m2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.glean.domain.entity.Subject;
import com.glean.service.SubjectResolver;

/**
 * A117 / A123 的纯逻辑单测（不连数据库、不启 Spring、不花一分钱）。
 *
 * <p>A117：`isSupersedable` 是「同 sha256 覆盖旧批次」的唯一判定点，必须只放行 `validated`；
 * 真实删除行为由探针验证（同一坏 CSV 预检 3 次 → `validated` 计数恒 1、row 不线性增长）。</p>
 *
 * <p>A123：关键词命中的纯函数分支（唯一命中 / 未命中 / 多命中 / ACTIVE 校验）。</p>
 */
class SubjectAndImportRulesTest {

    // ------------------------------------------------------------------ A117

    @Test
    void supersedeOnlyValidated() {
        assertTrue(invokeSupersedable("validated"));
        assertFalse(invokeSupersedable("applied"));
        assertFalse(invokeSupersedable("rolled_back"));
        assertFalse(invokeSupersedable("failed"));
        assertFalse(invokeSupersedable(null));
    }

    private static boolean invokeSupersedable(String status) {
        try {
            Class<?> type = Class.forName("com.glean.service.PublicImportService");
            java.lang.reflect.Method method = type.getDeclaredMethod("isSupersedable", String.class);
            method.setAccessible(true);
            return (boolean) method.invoke(null, status);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ A123

    private static final Map<String, List<String>> KEYWORDS = Map.of(
            "MATH", List.of("极限", "导数", "积分"),
            "NETWORK", List.of("TCP", "子网", "交换机"));

    @Test
    void matchesUniqueSubject() {
        assertEquals(Set.of("MATH"), SubjectResolver.matchedSubjects(KEYWORDS, "求极限 $\\lim_{x\\to 0}\\frac{\\sin x}{x}$"));
        assertEquals(Set.of("NETWORK"), SubjectResolver.matchedSubjects(KEYWORDS, "TCP 三次握手后窗口如何变化"));
    }

    @Test
    void noMatchReturnsEmptySet() {
        assertTrue(SubjectResolver.matchedSubjects(KEYWORDS, "这道题讲的是天气与心情。").isEmpty());
        assertTrue(SubjectResolver.matchedSubjects(KEYWORDS, "").isEmpty());
        assertTrue(SubjectResolver.matchedSubjects(KEYWORDS, null).isEmpty());
    }

    @Test
    void ambiguousMatchHitsTwoSubjects() {
        assertEquals(Set.of("MATH", "NETWORK"),
                SubjectResolver.matchedSubjects(KEYWORDS, "用积分说明 TCP 拥塞窗口"));
    }

    /**
     * A123 判据：三类样板题各 3 道，纯数学 / 纯计网各 3 道必须唯一命中（命中率 ≥0.8），
     * 混合题型必须命中 ≥2 个学科从而「不唯一 → 保持原值」。
     */
    @Test
    void defaultKeywordTableHitRateOnSamples() {
        Map<String, List<String>> keywords = new com.glean.config.GleanProperties().getAi().getSubjectKeywords();

        List<String> math = List.of(
                "求极限 $\\lim_{x\\to 0}\\frac{\\sin x}{x}$",
                "已知函数 $f(x)=x^2$，求其导数并讨论单调性",
                "计算定积分 $\\int_0^1 x^2\\,dx$");
        List<String> network = List.of(
                "TCP 三次握手的过程与 SYN 重传",
                "给定 IP 地址与子网掩码，求可用主机数",
                "交换机与路由器在二层三层的区别");
        List<String> mixed = List.of(
                "用积分思想解释 TCP 拥塞窗口的增长",
                "子网划分的排列组合有多少种",
                "用概率论分析 HTTP 请求的到达分布");

        int pureHits = 0;
        for (String stem : math) {
            if (Set.of("MATH").equals(SubjectResolver.matchedSubjects(keywords, stem))) {
                pureHits++;
            }
        }
        for (String stem : network) {
            if (Set.of("NETWORK").equals(SubjectResolver.matchedSubjects(keywords, stem))) {
                pureHits++;
            }
        }
        assertTrue(pureHits >= 5, "纯题命中数应 ≥5（6 道，命中率 ≥0.8），实际 " + pureHits);
        for (String stem : mixed) {
            assertTrue(SubjectResolver.matchedSubjects(keywords, stem).size() >= 2,
                    "混合题应命中多学科从而保持原值：" + stem);
        }
    }

    @Test
    void onlyActiveSubjectIsAccepted() {
        Subject active = new Subject();
        active.setCode("MATH");
        active.setStatus("ACTIVE");
        Subject disabled = new Subject();
        disabled.setCode("MATH");
        disabled.setStatus("DISABLED");
        assertTrue(SubjectResolver.isActiveSubject(active));
        assertFalse(SubjectResolver.isActiveSubject(disabled));
        assertFalse(SubjectResolver.isActiveSubject(null));
    }
}
