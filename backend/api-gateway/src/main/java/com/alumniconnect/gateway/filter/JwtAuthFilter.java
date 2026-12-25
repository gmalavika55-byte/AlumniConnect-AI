package com.alumniconnect.gateway.filter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Set;

@Component
public class JwtAuthFilter implements GlobalFilter, Ordered {

    private static final Set<String> VALID_ROLES = Set.of("STUDENT", "ALUMNI", "ADMIN");

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${gateway.internal-secret:}")
    private String gatewayInternalSecret;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // 1. Always allow CORS preflight OPTIONS without JWT validation
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        // Fail closed if gateway internal secret is not configured
        if (gatewayInternalSecret == null || gatewayInternalSecret.isBlank()) {
            return onError(exchange, "Gateway internal secret is not configured.", HttpStatus.SERVICE_UNAVAILABLE);
        }

        // 2. Public endpoints bypass JWT but still receive the internal gateway secret (never spoofed headers)
        if (isPublicEndpoint(path)) {
            ServerHttpRequest sanitizedPublicRequest = request.mutate()
                    .headers(headers -> {
                        headers.remove("X-User-Id");
                        headers.remove("X-User-Role");
                        headers.remove("X-Internal-Service");
                        headers.set("X-Gateway-Secret", gatewayInternalSecret);
                    })
                    .build();
            return chain.filter(exchange.mutate().request(sanitizedPublicRequest).build());
        }

        // 3. Validate Authorization header
        if (!request.getHeaders().containsKey(HttpHeaders.AUTHORIZATION)) {
            return onError(exchange, "No Authorization Header", HttpStatus.UNAUTHORIZED);
        }

        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return onError(exchange, "Invalid Authorization Header format", HttpStatus.UNAUTHORIZED);
        }

        String token = authHeader.substring(7);

        try {
            // 4. Parse and validate JWT
            Key key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();

            Object rawUserId = claims.get("userId");
            Object rawRole = claims.get("role");
            String userId = rawUserId != null ? String.valueOf(rawUserId).trim() : "";
            String role = rawRole != null ? String.valueOf(rawRole).trim().toUpperCase() : "";

            if (userId.isEmpty() || !VALID_ROLES.contains(role)) {
                return onError(exchange, "Invalid user role claim", HttpStatus.FORBIDDEN);
            }

            // 5. Enforce route-level Role-Based Access Control (RBAC)
            if (!isAuthorized(path, role)) {
                return onError(exchange, "Access denied for role: " + role, HttpStatus.FORBIDDEN);
            }

            // 6. Strip any client-supplied internal headers and set trusted gateway identity headers
            ServerHttpRequest mutatedRequest = request.mutate()
                    .headers(headers -> {
                        headers.remove("X-Internal-Service");
                        headers.set("X-User-Id", userId);
                        headers.set("X-User-Role", role);
                        headers.set("X-Gateway-Secret", gatewayInternalSecret);
                    })
                    .build();

            return chain.filter(exchange.mutate().request(mutatedRequest).build());

        } catch (Exception e) {
            return onError(exchange, "JWT signature or expiration validation failed", HttpStatus.UNAUTHORIZED);
        }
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
                || path.startsWith("/fundraising/add")
                || path.startsWith("/fundraising/update")
                || path.startsWith("/fundraising/delete")
                || path.startsWith("/fundraising/donations/all")
                || path.startsWith("/fundraising/donations/campaign")
                || path.startsWith("/analytics")
                || path.startsWith("/career")
                || path.startsWith("/placement")
                || path.startsWith("/ai/career")
                || path.startsWith("/event/registrations/event")
                || path.startsWith("/mentorship/delete")
                || path.startsWith("/notification/delete");
    }

    private boolean isAdminOrAlumniPath(String path) {
        return path.startsWith("/event/add")
                || path.startsWith("/event/update")
                || path.startsWith("/event/delete")
                || path.startsWith("/event/registrations/organizer")
                || path.startsWith("/mentorship/accept")
                || path.startsWith("/mentorship/reject")
                || path.startsWith("/mentorship/complete")
                || path.startsWith("/alumni/update")
                || path.startsWith("/alumni/login")
                || path.matches("^/alumni/[^/]+/resume/upload.*")
                || path.startsWith("/student/directory")
                || path.startsWith("/fundraising/donate")
                || path.startsWith("/fundraising/donations/alumni")
                || path.startsWith("/fundraising/payment");
    }

    private boolean isStudentOrAdminPath(String path) {
        return path.startsWith("/mentorship/add")
                || path.startsWith("/mentorship/cancel")
                || path.startsWith("/mentorship/ai")
                || path.startsWith("/student/login")
                || path.matches("^/student/[^/]+/resume/upload.*")
                || path.startsWith("/certificate/add")
                || path.startsWith("/certificate/upload")
                || path.startsWith("/certificate/update")
                || path.startsWith("/certificate/delete");
    }

    private boolean isPublicEndpoint(String path) {
        return path.startsWith("/auth/login") ||
               path.startsWith("/auth/register/student") ||
               path.startsWith("/auth/register/alumni") ||
               path.startsWith("/auth/student/register") ||
               path.startsWith("/auth/alumni/register") ||
               path.startsWith("/auth/forgot-password") ||
               path.startsWith("/auth/verify-otp") ||
               path.startsWith("/auth/reset-password") ||
               path.contains("/swagger-ui") ||
               path.contains("/v3/api-docs");
    }

    private Mono<Void> onError(ServerWebExchange exchange, String err, HttpStatus status) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String escaped = err.replace("\"", "\\\"");
        String body = "{\"error\":\"" + status.getReasonPhrase() + "\",\"message\":\"" + escaped + "\"}";
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -1; // Highest priority filter
    }
}
