package com.kjh.member.security;

import com.kjh.member.common.adapter.in.web.ErrorResponse;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public final class InternalTokenFilter extends OncePerRequestFilter {

    public static final String ACCOUNT_ID_ATTRIBUTE = "member.authenticatedAccountId";
    private final InternalTokenVerifier verifier;
    private final ObjectMapper json;

    public InternalTokenFilter(InternalTokenVerifier verifier, ObjectMapper json) {
        this.verifier = verifier;
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // MVC ignores matrix parameters when matching routes; they must not bypass authentication.
        String path = request.getServletPath().replaceAll(";[^/]*", "");
        return !path.startsWith("/api/") || path.equals("/api/docs") || path.equals("/api/docs/swagger-config");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var tokens = Collections.list(request.getHeaders("X-Internal-Token"));
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (tokens.isEmpty() && "GET".equals(request.getMethod())
                && path.matches("/api/members/(?!me(?:/|$))[^/;%]+(/(followers|following|follow-counts))?")) {
            chain.doFilter(request, response);
            return;
        }
        InternalIdentity identity;
        try {
            if (tokens.size() != 1 || tokens.get(0).isBlank()) {
                throw new IllegalArgumentException("A single token is required");
            }
            identity = verifier.verify(tokens.get(0));
        } catch (JwtException | IllegalArgumentException exception) {
            reject(response, 401, "UNAUTHORIZED", "인증 정보가 없거나 올바르지 않습니다.");
            return;
        }
        if (!authorized(request, identity)) {
            reject(response, 403, "FORBIDDEN", "접근 권한이 없습니다.");
            return;
        }
        if (!identity.isService()) {
            request.setAttribute(ACCOUNT_ID_ATTRIBUTE, identity.accountId());
        }
        chain.doFilter(request, response);
    }

    private static boolean authorized(HttpServletRequest request, InternalIdentity identity) {
        String path = request.getServletPath();
        if (!identity.isService()) {
            // Covers /api/members/me and /api/members/{handle} as well as the follow lists and counts.
            if ("GET".equals(request.getMethod())
                    && path.matches("/api/members/[^/;]+(/(followers|following|follow-counts))?")) {
                return true;
            }
            // The services reject a path handle that is not the caller's own.
            if (path.matches("/api/members/[^/;]+/following/[^/;]+")) {
                return "PUT".equals(request.getMethod()) || "DELETE".equals(request.getMethod());
            }
            return path.matches("/api/members/[^/;%]+") && "PATCH".equals(request.getMethod());
        }
        if (path.matches("/api/internal/members/[^/;]+/status") && "GET".equals(request.getMethod())) {
            return identity.grants("moderation-service", "member-status:read");
        }
        if (path.matches("/api/internal/profiles/[^/]+")
                && ("POST".equals(request.getMethod()) || "GET".equals(request.getMethod()))) {
            return identity.grants("auth-service", "profiles:create");
        }
        if (path.matches("/api/internal/profiles/[^/]+") && "DELETE".equals(request.getMethod())) {
            return identity.grants("auth-service", "profiles:withdraw");
        }
        return "GET".equals(request.getMethod()) && path.equals("/api/internal/nicknames/availability")
                && identity.grants("auth-service", "nicknames:read");
    }

    private void reject(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        json.writeValue(response.getOutputStream(), new ErrorResponse(status, code, message, null));
    }
}
