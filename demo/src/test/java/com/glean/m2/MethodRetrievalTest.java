package com.glean.m2;

import com.glean.TestDatabaseSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.glean.mapper.MethodCandidateRow;
import com.glean.service.MethodRetrievalService;

/**
 * A59 前置闸门：公共库方法覆盖率 + 取数（真库，只读）。
 * 运行：DB_PORT=15432 且 demo-db 容器在跑；`mvnw -B test -Dtest=MethodRetrievalTest`。
 */
@SpringBootTest
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "GLEAN_DB_TESTS", matches = "true")
class MethodRetrievalTest extends TestDatabaseSupport {

    @Autowired
    private MethodRetrievalService methodRetrievalService;

    @Test
    void coverageIsComputedFromRealLibrary() {
        MethodRetrievalService.Coverage coverage = methodRetrievalService.coverage();
        assertTrue(coverage.total() > 0, "公共库应有在册公共题");
        assertTrue(coverage.withMethod() >= 0);
        assertEquals(coverage.total() == 0 ? 0.0 : Math.round(1000.0 * coverage.withMethod() / coverage.total()) / 10.0,
                coverage.percent(), 0.01);
    }

    @Test
    void retrieveReturnsCandidatesWithKnowledgePointCode() {
        MethodRetrievalService.Retrieval retrieval = methodRetrievalService.retrieve("MATH", 2);
        List<MethodCandidateRow> candidates = retrieval.candidates();
        assertFalse(candidates.isEmpty(), "MATH 应有方法非空的公共题");
        assertTrue(candidates.size() <= 2, "最多取 2 条");
        for (MethodCandidateRow row : candidates) {
            assertTrue(row.id() != null && row.id() > 0);
            assertTrue(row.code() != null && !row.code().isBlank(), "必须能关联出 knowledge_point.code");
            assertTrue(row.methodMd() != null && !row.methodMd().isBlank());
        }
    }

    @Test
    void unknownSubjectYieldsEmptyList() {
        MethodRetrievalService.Retrieval retrieval = methodRetrievalService.retrieve("PHYSICS", 2);
        assertTrue(retrieval.candidates().isEmpty(), "不存在的学科不应取到候选");
    }
}
