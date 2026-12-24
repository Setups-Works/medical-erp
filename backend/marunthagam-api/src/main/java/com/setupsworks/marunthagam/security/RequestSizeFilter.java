package com.setupsworks.marunthagam.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects an oversized JSON body before it is read (SEC-10): 413 Problem Details {@code COMMON_PAYLOAD_TOO_LARGE}.
 * Multipart uploads are skipped here; {@code spring.servlet.multipart.max-request-size} caps them. The limit comes
 * from {@code meno.rate-limit.max-request-bytes}. The check uses Content-Length; nginx (client_max_body_size) also
 * caps chunked bodies where nginx fronts the API.
 */
class RequestSizeFilter extends OncePerRequestFilter {

    private final long maxBytes;

    RequestSizeFilter(RateLimitProperties properties) {
        this.maxBytes = properties.enabled() ? properties.maxRequestBytes() : 0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String contentType = request.getContentType();
        boolean multipart = contentType != null && contentType.toLowerCase(java.util.Locale.ROOT).startsWith("multipart/");
        if (maxBytes > 0 && !multipart && request.getContentLengthLong() > maxBytes) {
            response.setStatus(413);
            response.setContentType("application/problem+json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("""
                    {"type":"https://meno.app/problems/common-payload-too-large","title":"Payload Too Large",\
                    "status":413,"detail":"That request is too large. Please send less data.",\
                    "code":"COMMON_PAYLOAD_TOO_LARGE"}""");
            return;
        }
        chain.doFilter(request, response);
    }
}
