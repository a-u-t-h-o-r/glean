package com.glean.config;

import java.io.IOException;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.glean.common.error.ErrorCode;
import com.glean.common.web.ErrorResponseWriter;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Security 7 无状态配置（backend-guide §10 / §19.2）：
 * csrf 关、permitAll 白名单、401→GLEAN-1001、403→GLEAN-1006，JWT 过滤器在 UsernamePasswordAuthenticationFilter 之前。
 */
@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder(com.glean.config.GleanProperties props) {
        return new BCryptPasswordEncoder(props.getJwt().getBcryptStrength());
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            JwtAuthenticationFilter jwtFilter,
            ErrorResponseWriter errorWriter,
            com.glean.config.GleanProperties props) throws IOException {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // SSE 收流后的 ASYNC dispatch 与错误页 ERROR dispatch 会再次走过滤链，
                        // 此时 SecurityContext 不随异步线程传播，必须放行，否则响应已提交时报 Access Denied 并断流。
                        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/auth", "/api/auth/**").permitAll()
                        .requestMatchers("/api/meta/enums").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .permitAll()
                        // A106：管理台全部端点仅 ADMIN，非 admin 一律 403 GLEAN-1006
                        .requestMatchers("/api/admin", "/api/admin/**").hasRole("ADMIN")
                        // A108：公共库对普通用户不可见（原为匿名白名单），只读端点也仅 ADMIN
                        .requestMatchers("/api/public", "/api/public/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, ex) -> errorWriter.write(response,
                                ErrorCode.UNAUTHENTICATED))
                        .accessDeniedHandler((request, response, ex) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            errorWriter.write(response, ErrorCode.FORBIDDEN);
                        }))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
