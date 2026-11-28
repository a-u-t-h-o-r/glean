package com.glean;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * A70（docs/agent-todos-018.md §1）：真库测试的数据库隔离。
 *
 * <p>问题：只要测试让 Spring 上下文启动（Flyway 迁移、{@code @Scheduled} 兜底扫描都会跑），
 * 默认配置连的就是开发库 {@code glean} —— 于是「跑一次 DB 测试」等于「对开发库执行一遍迁移并可能写入数据」。
 *
 * <p>做法：所有会启动 Spring 上下文的测试继承本类，由 {@link DynamicPropertySource} 把
 * {@code spring.datasource.url} 指到独立库 {@code glean_test}。
 * 不覆盖任何默认配置文件（{@code src/main/resources/application*.yml} 一字未动），
 * 因此开发/联调用的 {@code glean} 库不会被测试触碰。
 *
 * <p>首次跑 DB 测试前先建库（只需一次）：
 * <pre>
 * docker exec demo-db psql -U glean -d postgres -c "CREATE DATABASE glean_test OWNER glean"
 * </pre>
 * 想从头再来：{@code DROP DATABASE glean_test} 后重建，下一次测试跑会把 V1..V10 全部应用一遍。
 * 连接参数可用 {@code TEST_DB_HOST}/{@code TEST_DB_PORT} 覆盖，缺省回落到 {@code DB_HOST}/{@code DB_PORT}
 * 与本地 compose 的 15432。
 */
public abstract class TestDatabaseSupport {

    /** 测试专用库名；与开发库 {@code glean} 刻意区分。 */
    public static final String TEST_DB_NAME = "glean_test";

    @DynamicPropertySource
    static void datasourceForTests(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", TestDatabaseSupport::jdbcUrl);
    }

    static String jdbcUrl() {
        String host = env("TEST_DB_HOST", env("DB_HOST", "127.0.0.1"));
        String port = env("TEST_DB_PORT", env("DB_PORT", "15432"));
        return "jdbc:postgresql://" + host + ":" + port + "/" + TEST_DB_NAME;
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
