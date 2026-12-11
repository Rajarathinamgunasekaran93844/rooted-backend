package com.rooted.rooted_backend.config;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class ApiProxyAuthenticationFilter extends OncePerRequestFilter {

    private static final String PROXY_TOKEN_HEADER = "X-Rooted-Proxy-Token";

    private final byte[] configuredToken;

    public ApiProxyAuthenticationFilter(@Value("${rooted.api.proxy-token:}") String configuredToken) {
        this.configuredToken = configuredToken.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String path = request.getServletPath();
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        if (request.getMethod().equals("GET") && path.startsWith("/api/catalog/")) {
            response.setHeader("Cache-Control", "public, max-age=300, s-maxage=300, stale-while-revalidate=86400");
        } else {
            response.setHeader("Cache-Control", "no-store");
        }

        boolean isSignedWebhook = path.equals("/api/music/webhook") && request.getMethod().equals("POST");
        boolean requiresProxyAuthentication = path.equals("/api/subscriptions")
                || path.startsWith("/api/subscriptions/")
                || path.equals("/api/newsletter")
                || path.startsWith("/api/newsletter/")
                || path.startsWith("/api/music/");
        if (isSignedWebhook || !requiresProxyAuthentication) {
            filterChain.doFilter(request, response);
            return;
        }

        String suppliedToken = request.getHeader(PROXY_TOKEN_HEADER);
        boolean tokenMatches = configuredToken.length > 0
                && suppliedToken != null
                && MessageDigest.isEqual(configuredToken, suppliedToken.getBytes(StandardCharsets.UTF_8));
        boolean localDevelopmentRequest = configuredToken.length == 0 && isLoopback(request.getRemoteAddr());

        if (tokenMatches || localDevelopmentRequest) {
            filterChain.doFilter(request, response);
            return;
        }

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("{\"message\":\"Forbidden.\"}");
    }

    private boolean isLoopback(String address) {
        try {
            return InetAddress.getByName(address).isLoopbackAddress();
        } catch (Exception exception) {
            return false;
        }
    }
}
