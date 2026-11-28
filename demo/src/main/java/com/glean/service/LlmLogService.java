package com.glean.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.glean.config.GleanProperties;
import com.glean.domain.entity.LlmCallLog;
import com.glean.mapper.LlmCallLogMapper;

/**
 * 每次模型调用都写 llm_call_log（含失败，api-spec 铁律 / backend-guide §9.6）。
 * 独立事务：主流程回滚不得吞掉日志；拿不到 usage 记 null，不记 0。
 */
@Service
public class LlmLogService {

    private static final Logger log = LoggerFactory.getLogger(LlmLogService.class);
    private static final BigDecimal ONE_MILLION = new BigDecimal("1000000");

    private final LlmCallLogMapper mapper;
    private final GleanProperties props;

    public LlmLogService(LlmCallLogMapper mapper, GleanProperties props) {
        this.mapper = mapper;
        this.props = props;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long userId, Long sessionId, Long messageId, String purpose, String provider, String model,
            Integer tokensIn, Integer tokensOut, Integer latencyMs, boolean ok, String errorCode) {
        insert(userId, sessionId, messageId, purpose, provider, model, tokensIn, tokensOut, latencyMs, ok, errorCode,
                null);
    }

    /** A53：带 selfCorrectionDetected 的版本（仅 purpose=SEDIMENT 传入非 null）。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long userId, Long sessionId, Long messageId, String purpose, String provider, String model,
            Integer tokensIn, Integer tokensOut, Integer latencyMs, boolean ok, String errorCode,
            Boolean selfCorrectionDetected) {
        insert(userId, sessionId, messageId, purpose, provider, model, tokensIn, tokensOut, latencyMs, ok, errorCode,
                selfCorrectionDetected);
    }

    private void insert(Long userId, Long sessionId, Long messageId, String purpose, String provider, String model,
            Integer tokensIn, Integer tokensOut, Integer latencyMs, boolean ok, String errorCode,
            Boolean selfCorrectionDetected) {
        try {
            LlmCallLog row = new LlmCallLog();
            row.setUserId(userId);
            row.setSessionId(sessionId);
            row.setMessageId(messageId);
            row.setPurpose(purpose);
            row.setProvider(provider);
            row.setModel(model);
            row.setTokensIn(tokensIn);
            row.setTokensOut(tokensOut);
            row.setLatencyMs(latencyMs);
            row.setOk(ok);
            row.setErrorCode(errorCode);
            row.setSelfCorrectionDetected(selfCorrectionDetected);
            row.setCostCny(cost(provider, tokensIn, tokensOut));
            mapper.insert(row);
            warnIfOverBudget(userId);
        } catch (Exception e) {
            // 日志失败绝不能影响业务
            log.warn("llm_call_log 写入失败 purpose={} err={}", purpose, e.toString());
        }
    }

    /**
     * 向量化调用日志（purpose=EMBED）：只计输入 token，单价取 glean.cost.price.embedding
     * （backend-guide §9.6：embedding 只算 in）。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordEmbedding(Long userId, String model, Integer tokensIn, Integer latencyMs, boolean ok,
            String errorCode) {
        try {
            LlmCallLog row = new LlmCallLog();
            row.setUserId(userId);
            row.setPurpose("EMBED");
            row.setProvider("bailian");
            row.setModel(model);
            row.setTokensIn(tokensIn);
            row.setTokensOut(null);
            row.setLatencyMs(latencyMs);
            row.setOk(ok);
            row.setErrorCode(errorCode);
            row.setCostCny(costEmbedding(tokensIn));
            mapper.insert(row);
            warnIfOverBudget(userId);
        } catch (Exception e) {
            // 日志失败绝不能影响业务
            log.warn("llm_call_log(EMBED) 写入失败 model={} err={}", model, e.toString());
        }
    }

    private BigDecimal costEmbedding(Integer tokensIn) {
        if (tokensIn == null) {
            return null;
        }
        GleanProperties.Price price = props.getCost().getPrice();
        BigDecimal in = BigDecimal.valueOf(tokensIn).divide(ONE_MILLION, 10, RoundingMode.HALF_UP);
        return in.multiply(price.getEmbedding()).setScale(4, RoundingMode.HALF_UP);
    }

    private BigDecimal cost(String provider, Integer tokensIn, Integer tokensOut) {
        if (tokensIn == null && tokensOut == null) {
            return null;
        }
        GleanProperties.Price price = props.getCost().getPrice();
        BigDecimal in = BigDecimal.valueOf(tokensIn == null ? 0 : tokensIn).divide(ONE_MILLION, 10, RoundingMode.HALF_UP);
        BigDecimal out = BigDecimal.valueOf(tokensOut == null ? 0 : tokensOut).divide(ONE_MILLION, 10, RoundingMode.HALF_UP);
        boolean bailian = "bailian".equals(provider);
        BigDecimal priceIn = bailian ? price.getVisionIn() : price.getDeepseekIn();
        BigDecimal priceOut = bailian ? price.getVisionOut() : price.getDeepseekOut();
        return in.multiply(priceIn).add(out.multiply(priceOut)).setScale(4, RoundingMode.HALF_UP);
    }

    /** 成本护栏（backend-guide §15）：只 log.warn，不拒绝、不降级。 */
    private void warnIfOverBudget(Long userId) {
        if (userId == null) {
            return;
        }
        OffsetDateTime startOfDay = OffsetDateTime.now().withHour(0).withMinute(0).withSecond(0).withNano(0);
        var rows = mapper.selectObjs(Wrappers.<LlmCallLog>lambdaQuery()
                .select(LlmCallLog::getCostCny)
                .eq(LlmCallLog::getUserId, userId)
                .ge(LlmCallLog::getCreatedAt, startOfDay));
        BigDecimal total = BigDecimal.ZERO;
        for (Object value : rows) {
            if (value instanceof BigDecimal amount) {
                total = total.add(amount);
            }
        }
        if (total.compareTo(props.getCost().getWarnThresholdCnyPerUserDay()) > 0) {
            log.warn("用户当日模型成本超阈值 userId={} costCny={} threshold={}", userId, total,
                    props.getCost().getWarnThresholdCnyPerUserDay());
        }
    }
}
