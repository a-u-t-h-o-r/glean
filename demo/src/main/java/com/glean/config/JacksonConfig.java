package com.glean.config;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.module.SimpleModule;

/**
 * Jackson 3 时间口径（api-spec §2.1：ISO-8601 带偏移、含秒、不含毫秒）。
 * 两个都必须做：
 * 1) 关 WRITE_DATES_AS_TIMESTAMPS —— Jackson 3 把它从 SerializationFeature 搬到了 DateTimeFeature，
 *    所以原来的 spring.jackson.write-dates-as-timestamps 配置键会让 Boot 启动失败；
 * 2) OffsetDateTime 用固定格式 yyyy-MM-dd'T'HH:mm:ssXXX —— 否则水合自 timestamptz 的值会带微秒。
 */
@Configuration
public class JacksonConfig {

    private static final DateTimeFormatter ISO_SECONDS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private static final class OffsetDateTimeSecondsSerializer extends ValueSerializer<OffsetDateTime> {
        @Override
        public void serialize(OffsetDateTime value, JsonGenerator gen, SerializationContext context) {
            gen.writeString(ISO_SECONDS.format(value));
        }
    }

    @Bean
    JsonMapperBuilderCustomizer gleanDateTimeCustomizer() {
        SimpleModule module = new SimpleModule("glean-datetime");
        module.addSerializer(OffsetDateTime.class, new OffsetDateTimeSecondsSerializer());
        return builder -> builder.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS).addModule(module);
    }
}
