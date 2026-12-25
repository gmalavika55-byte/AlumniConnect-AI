package com.alumniconnect.mentorship.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * Verifies gateway trust header and enforces service-level role authorization for mentorship-service.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayAuthFilter extends OncePerRequestFilter {

    private static final Set<String> VALID_ROLES = Set.of("STUDENT", "ALUMNI", "ADMIN");

    @Value("${gateway.internal-secret:}")
    private String gatewayInternalSecret;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String path = request.getRequestURI();

        if (HttpMethod.OPTIONS.matches(request.getMethod())
                || "/".equals(path)
                || "/actuator/health".equals(path)
                || path.contains("/swagger-ui")
                || path.contains("/v3/api-docs")) {
            filterChain.doFilter(request, response);
            return;
        }

        if (gatewayInternalSecret == null || gatewayInternalSecret.isBlank()
                || !constantTimeEquals(request.getHeader("X-Gateway-Secret"), gatewayInternalSecret)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Direct microservice access is not allowed.");
            return;
        }

        if ("true".equalsIgnoreCase(request.getHeader("X-Internal-Service"))) {
            filterChain.doFilter(request, response);
            return;
        }

        String roleHeader = request.getHeader("X-User-Role");
        String role = roleHeader != null ? roleHeader.trim().toUpperCase() : "";
        if (!VALID_ROLES.contains(role)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Missing or invalid authenticated user role.");
            return;
        }

        if (path.startsWith("/mentorship/delete") && !"ADMIN".equals(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Access denied for role: " + role);
            return;
        }

        if ((path.startsWith("/mentorship/accept")
                || path.startsWith("/mentorship/reject")
                || path.startsWith("/mentorship/complete"))
                && !("ADMIN".equals(role) || "ALUMNI".equals(role))) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Access denied for role: " + role);
            return;
        }

        if ((path.startsWith("/mentorship/add")
                || path.startsWith("/mentorship/cancel")
                || path.startsWith("/mentorship/ai"))
                && !("STUDENT".equals(role) || "ADMIN".equals(role))) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Access denied for role: " + role);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean constantTimeEquals(String provided, String expected) {
        if (provided == null || expected == null) {
            return false;
        }
        return MessageDigest.isEqual(
                provided.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        String escaped = message.replace("\"", "\\\"");
        response.getWriter().write("{\"error\":\"" + (status == 403 ? "Forbidden" : "Unauthorized") + "\",\"message\":\"" + escaped + "\"}");
    }
}
