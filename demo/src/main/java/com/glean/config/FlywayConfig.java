package com.glean.config;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Boot 4 把自动配置拆成独立模块（spring-boot-flyway），当前依赖只按 backend-guide §2 引了
 * flyway-core + flyway-database-postgresql，没有 autoconfigure 模块，因此这里显式建 Flyway Bean：
 * 容器启动时按 classpath:db/migration 顺序执行 V1、V2（每个文件一个事务）。
 */
@Configuration
public class FlywayConfig {

    @Bean(initMethod = "migrate")
    Flyway flyway(DataSource dataSource) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .load();
    }
}
