package com.alumniconnect.auth.config;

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
 * Verifies that every API request arrives through the trusted API Gateway (or an
 * authenticated internal microservice) and enforces defense-in-depth RBAC.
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

        // Allow CORS preflight and safe root/health probes
        if (HttpMethod.OPTIONS.matches(request.getMethod())
                || "/".equals(path)
                || "/actuator/health".equals(path)
                || path.contains("/swagger-ui")
                || path.contains("/v3/api-docs")) {
            filterChain.doFilter(request, response);
            return;
        }

        String providedSecret = request.getHeader("X-Gateway-Secret");
        if (gatewayInternalSecret == null || gatewayInternalSecret.isBlank()
                || !constantTimeEquals(providedSecret, gatewayInternalSecret)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Direct microservice access is not allowed.");
            return;
        }

        // Public auth flows routed through the API Gateway do not require a user JWT
        if (isPublicAuthPath(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Trusted service-to-service calls carry X-Internal-Service=true alongside the secret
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

        if (!isAuthorized(path, role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Access denied for role: " + role);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isAuthorized(String path, String role) {
        if (isAdminOnlyPath(path)) {
            return "ADMIN".equals(role);
        }
        if (isAdminOrAlumniPath(path)) {
            return "ADMIN".equals(role) || "ALUMNI".equals(role);
        }
        if (isStudentOrAdminPath(path)) {
            return "STUDENT".equals(role) || "ADMIN".equals(role);
        }
        return true;
    }

    private boolean isAdminOnlyPath(String path) {
        return path.startsWith("/admin")
                || path.startsWith("/student/getall")
                || path.startsWith("/student/add")
                || path.startsWith("/student/delete")
                || path.startsWith("/alumni/add")
                || path.startsWith("/alumni/delete")
                || path.startsWith("/notification/delete");
    }

    private boolean isAdminOrAlumniPath(String path) {
        return path.startsWith("/alumni/update")
                || path.startsWith("/alumni/login")
                || path.matches("^/alumni/[^/]+/resume/upload.*")
                || path.startsWith("/alumni/resume/download")
                || path.matches("^/alumni/[^/]+/resume/?$")
                || path.startsWith("/student/directory");
    }

    private boolean isStudentOrAdminPath(String path) {
        return path.startsWith("/student/login")
                || path.matches("^/student/[^/]+/resume/upload.*")
                || path.startsWith("/certificate/add")
                || path.startsWith("/certificate/upload")
                || path.startsWith("/certificate/update")
                || path.startsWith("/certificate/delete");
    }

    private boolean isPublicAuthPath(String path) {
        return path.startsWith("/auth/login")
                || path.startsWith("/auth/register/student")
                || path.startsWith("/auth/register/alumni")
                || path.startsWith("/auth/student/register")
                || path.startsWith("/auth/alumni/register")
                || path.startsWith("/auth/forgot-password")
                || path.startsWith("/auth/verify-otp")
                || path.startsWith("/auth/reset-password");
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
