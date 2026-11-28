package com.glean.common.web;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;

/** 取当前登录用户 id（Security 上下文里 principal 就是 userId）。 */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Long id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Long userId)) {
            throw new GleanException(ErrorCode.UNAUTHENTICATED);
        }
        return userId;
    }
}
