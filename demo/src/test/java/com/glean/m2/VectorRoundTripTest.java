package com.glean.m2;

import com.glean.TestDatabaseSupport;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.glean.domain.entity.AppUser;
import com.glean.domain.entity.LlmCallLog;
import com.glean.domain.entity.Sediment;
import com.glean.mapper.AppUserMapper;
import com.glean.mapper.LlmCallLogMapper;
import com.glean.mapper.SedimentMapper;
import com.glean.service.EmbeddingService;

/**
 * M2 第一块的落地校验：
 * 1) VectorTypeHandler 能否把 float[1024] 写进 vector(1024) 并原样读回（含 pgvector 的 <=> 距离查询）；
 * 2) EmbeddingService 打真实百炼上游时是否真的返回 1024 维，并写出一条 purpose=EMBED 的 llm_call_log。
 * 测试数据自建自删，不污染业务表。
 */
@SpringBootTest
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "GLEAN_DB_TESTS", matches = "true")
class VectorRoundTripTest extends TestDatabaseSupport {

    @Autowired
    private SedimentMapper sedimentMapper;

    @Autowired
    private AppUserMapper appUserMapper;

    @Autowired
    private LlmCallLogMapper llmCallLogMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EmbeddingService embeddingService;

    @Test
    void vectorRoundTripThroughMybatis() {
        Long userId = createUser();
        Long sedimentId = null;
        try {
            float[] vector = new float[1024];
            for (int i = 0; i < vector.length; i++) {
                vector[i] = (float) ((i % 7) * 0.125);
            }
            Sediment row = new Sediment();
            row.setUserId(userId);
            row.setSubject("MATH");
            row.setStemMd("向量读写往返用例");
            row.setSolutionMd("略");
            row.setStatus("draft");
            row.setErrorCauseSource("SYSTEM_GUESS");
            row.setConfidence(new BigDecimal("0.80"));
            row.setVersion(0);
            row.setEmbedding(vector);
            assertEquals(1, sedimentMapper.insert(row), "insert 应成功");
            sedimentId = row.getId();
            assertNotNull(sedimentId, "自增主键应回填");

            Sediment loaded = sedimentMapper.selectById(sedimentId);
            assertNotNull(loaded, "能按 id 读回");
            assertNotNull(loaded.getEmbedding(), "embedding 不为 null");
            assertEquals(1024, loaded.getEmbedding().length, "读回应为 1024 维");
            assertEquals(vector[1], loaded.getEmbedding()[1], 1e-6);
            assertEquals(vector[900], loaded.getEmbedding()[900], 1e-6);

            // pgvector 距离查询走真表（含 ix_sediment_embedding 可用的语法路径）
            Double distance = jdbcTemplate.queryForObject(
                    "select embedding <=> ?::vector from sediment where id = ?",
                    Double.class, literal(vector), sedimentId);
            assertNotNull(distance);
            assertEquals(0.0, distance, 1e-6, "与自身的余弦距离应为 0");
        } finally {
            if (sedimentId != null) {
                jdbcTemplate.update("delete from sediment where id = ?", sedimentId);
            }
            jdbcTemplate.update("delete from app_user where id = ?", userId);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "BAILIAN_API_KEY", matches = ".+")
    void embeddingRealUpstreamReturns1024() {
        Long userId = createUser();
        try {
            float[] vector = embeddingService.embed("求 f(x)=x^2 在 x=1 处的导数", userId);
            assertNotNull(vector, "真实上游应返回向量");
            assertEquals(1024, vector.length, "百炼 text-embedding 配置为 1024 维");
            boolean nonZero = false;
            for (float value : vector) {
                if (value != 0f) {
                    nonZero = true;
                    break;
                }
            }
            assertTrue(nonZero, "向量不应全为 0");

            List<LlmCallLog> rows = llmCallLogMapper.selectList(Wrappers.<LlmCallLog>lambdaQuery()
                    .eq(LlmCallLog::getUserId, userId)
                    .eq(LlmCallLog::getPurpose, "EMBED"));
            assertEquals(1, rows.size(), "应写入一条 EMBED 日志");
            LlmCallLog log = rows.get(0);
            assertEquals("bailian", log.getProvider());
            assertTrue(Boolean.TRUE.equals(log.getOk()));
            assertNull(log.getTokensOut(), "embedding 不产出 token，应记 null 而不是 0");
            assertNotNull(log.getCostCny(), "有 tokensIn 就应有成本");
        } finally {
            jdbcTemplate.update("delete from llm_call_log where user_id = ?", userId);
            jdbcTemplate.update("delete from app_user where id = ?", userId);
        }
    }

    private Long createUser() {
        AppUser user = new AppUser();
        user.setUsername("vec_" + UUID.randomUUID().toString().substring(0, 12));
        user.setPasswordHash("x");
        user.setDisplayName("vec-test");
        appUserMapper.insert(user);
        return user.getId();
    }

    private static String literal(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }
}
