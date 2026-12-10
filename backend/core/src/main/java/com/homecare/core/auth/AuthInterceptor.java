package com.homecare.core.auth;

import com.homecare.core.api.BusinessException;
import com.homecare.core.api.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

import java.lang.reflect.AnnotatedElement;
import java.util.Arrays;

@Component
public class AuthInterceptor implements AsyncHandlerInterceptor {
    private final JwtTokenService tokens;
    private final UserAuthLookup users;

    public AuthInterceptor(JwtTokenService tokens, UserAuthLookup users) {
        this.tokens = tokens;
        this.users = users;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        AuthContext.clear();
        if (CorsUtils.isPreFlightRequest(request) || !(handler instanceof HandlerMethod method)) {
            return true;
        }

        Access type = accessFor(method.getBeanType());
        Access endpoint = accessFor(method.getMethod());
        if (!type.requiresLogin() && !endpoint.requiresLogin()) {
            return true;
        }

        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }

        JwtTokenService.TokenIdentity identity = tokens.verify(authorization.substring(7));
        UserPrincipal principal = users.findPrincipalById(identity.userId())
                .filter(user -> user.role() == identity.role())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));

        if (!type.permits(principal.role()) || !endpoint.permits(principal.role())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if ((type.active() || endpoint.active()) && principal.status() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.USER_PAUSED);
        }
        AuthContext.set(principal);
        return true;
    }

    private static Access accessFor(AnnotatedElement target) {
        return new Access(AnnotatedElementUtils.hasAnnotation(target, RequireAuth.class),
                AnnotatedElementUtils.findMergedAnnotation(target, RequireRole.class),
                AnnotatedElementUtils.findMergedAnnotation(target, RequirePermission.class),
                AnnotatedElementUtils.hasAnnotation(target, RequireActiveUser.class));
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception exception) {
        AuthContext.clear();
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response,
                                                Object handler) {
        AuthContext.clear();
    }

    private record Access(boolean auth, RequireRole roles, RequirePermission permission, boolean active) {
        boolean requiresLogin() {
            return auth || roles != null || permission != null || active;
        }

        boolean permits(RoleCode role) {
            return (roles == null || Arrays.asList(roles.value()).contains(role))
                    && (permission == null || RolePermissionMatrix.allows(role, permission.value()));
        }
    }
}
