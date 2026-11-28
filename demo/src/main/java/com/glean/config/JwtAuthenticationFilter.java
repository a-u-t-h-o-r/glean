package com.glean.config;

import java.io.IOException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.glean.common.error.GleanException;
import com.glean.common.web.ErrorResponseWriter;
import com.glean.domain.entity.AppUser;
import com.glean.mapper.AppUserMapper;
import com.glean.service.JwtService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Bearer access token → SecurityContext（principal 为 userId）。
 * 无 token 时放行给 EntryPoint 返回 1001；有 token 但非法/过期直接以统一错误包返回 1001/1002。
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final ErrorResponseWriter errorWriter;
    private final AppUserMapper appUserMapper;

    public JwtAuthenticationFilter(JwtService jwtService, ErrorResponseWriter errorWriter,
            AppUserMapper appUserMapper) {
        this.jwtService = jwtService;
        this.errorWriter = errorWriter;
        this.appUserMapper = appUserMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            chain.doFilter(request, response);
            return;
        }
        String token = header.substring(BEARER.length()).trim();
        try {
            Long userId = jwtService.verifyAccessToken(token);
            // A106：角色读库，不再写死 ROLE_USER（改角色无需重新签发 token）
            String role = "USER";
            AppUser user = appUserMapper.selectById(userId);
            if (user == null) {
                log.debug("jwt subject not found: userId={}", userId);
                errorWriter.write(response, com.glean.common.error.ErrorCode.UNAUTHENTICATED);
                return;
            }
            if ("ADMIN".equalsIgnoreCase(user.getRole())) {
                role = "ADMIN";
            }
            var authentication = new UsernamePasswordAuthenticationToken(
                    userId, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (GleanException e) {
            log.debug("jwt rejected: {}", e.errorCode().code());
            errorWriter.write(response, e.errorCode());
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
