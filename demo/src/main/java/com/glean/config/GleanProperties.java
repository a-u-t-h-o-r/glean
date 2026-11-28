package com.glean.config;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Getter;
import lombok.Setter;

/**
 * 全部配置项来自 backend-guide §5，键名与其逐字一致（JWT 前缀按 backend-questions-answers-001 §B3 裁定为 glean.jwt.*）。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "glean")
public class GleanProperties {

    private Jwt jwt = new Jwt();
    private Upload upload = new Upload();
    private Ai ai = new Ai();
    private Gate gate = new Gate();
    private Sse sse = new Sse();
    private Async async = new Async();
    private Cost cost = new Cost();

    @Getter
    @Setter
    public static class Jwt {
        private String secret;
        private String issuer = "glean";
        private Duration accessTtl = Duration.ofHours(2);
        private Duration refreshTtl = Duration.ofDays(14);
        private int bcryptStrength = 12;
    }

    @Getter
    @Setter
    public static class Upload {
        private String dir = "./data/upload";
        private int pageRetentionDays = 10;
        private int softDeleteRetentionDays = 7;
        private int idempotencyRetentionDays = 30;
        private long maxBytes = 10L * 1024 * 1024;
        private int maxEdgePx = 4000;
    }

    @Getter
    @Setter
    public static class Ai {
        private int maxJsonRetries = 1;
        private DeepSeek deepseek = new DeepSeek();
        private Bailian bailian = new Bailian();
        private MethodInjection methodInjection = new MethodInjection();
        /**
         * A123：学科关键词表（学科 code → 关键词列表），键必须存在于学科词表且 ACTIVE 才会写入题目。
         * 走配置而非硬编码（agent-todos-026 A123 要求）。
         */
        private Map<String, List<String>> subjectKeywords = defaultSubjectKeywords();

        private static Map<String, List<String>> defaultSubjectKeywords() {
            Map<String, List<String>> keywords = new LinkedHashMap<>();
            keywords.put("MATH", List.of("极限", "导数", "微分", "积分", "矩阵", "行列式", "秩", "概率", "期望",
                    "方差", "函数", "方程", "不等式", "向量", "数列", "洛必达", "中值定理", "泰勒", "级数",
                    "排列组合", "重积分", "级数收敛"));
            keywords.put("NETWORK", List.of("TCP", "UDP", "IP", "子网", "掩码", "交换机", "路由器", "路由表", "以太网",
                    "三次握手", "四次挥手", "滑动窗口", "拥塞", "DNS", "HTTP", "OSPF", "VLAN", "CSMA"));
            return keywords;
        }
    }

    /** A61：方法层注入的 A/B 对照开关（默认关闭，关闭时行为与未接线时逐字一致）。 */
    @Getter
    @Setter
    public static class MethodInjection {
        private boolean enabled = false;
    }

    @Getter
    @Setter
    public static class DeepSeek {
        private String baseUrl = "https://api.deepseek.com/v1";
        private String apiKey;
        private String model = "deepseek-chat";
        private Duration timeout = Duration.ofSeconds(60);
    }

    @Getter
    @Setter
    public static class Bailian {
        private String baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1";
        private String apiKey;
        private String visionModel = "qwen-vl-max";
        private String embeddingModel = "text-embedding-v3";
        private int embeddingDimension = 1024;
    }

    @Getter
    @Setter
    public static class Gate {
        private double minConfidence = 0.55;
        private int maxQuestionsPerPage = 10;

        /**
         * 口径 69：单条闸门规则可单独关闭（`glean.gate.rules.noSolutionClaim: false`）。
         * 缺省空表 → 全部规则启用；只有显式写 false 才关。
         */
        private Map<String, Boolean> rules = new LinkedHashMap<>();
    }

    @Getter
    @Setter
    public static class Sse {
        private Duration timeout = Duration.ofMinutes(10);
        private Duration heartbeat = Duration.ofSeconds(15);
        private int maxConcurrentPerUser = 1;
    }

    @Getter
    @Setter
    public static class Async {
        private int coreSize = 2;
        private int maxSize = 4;
        private int queueCapacity = 50;
        private int maxRetries = 2;
    }

    @Getter
    @Setter
    public static class Cost {
        private BigDecimal warnThresholdCnyPerUserDay = new BigDecimal("5.00");
        private Price price = new Price();
    }

    @Getter
    @Setter
    public static class Price {
        private BigDecimal deepseekIn = new BigDecimal("2.00");
        private BigDecimal deepseekOut = new BigDecimal("8.00");
        private BigDecimal visionIn = new BigDecimal("3.00");
        private BigDecimal visionOut = new BigDecimal("9.00");
        private BigDecimal embedding = new BigDecimal("0.70");
    }
}
