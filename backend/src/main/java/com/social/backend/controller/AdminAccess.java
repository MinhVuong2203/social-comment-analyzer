package com.social.backend.controller;

import com.social.backend.dto.AdminResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
class AdminAccess {

    private final byte[] internalApiKey;

    AdminAccess(@Value("${admin.internal-api-key:${ADMIN_INTERNAL_API_KEY:}}") String internalApiKey) {
        this.internalApiKey = internalApiKey.isBlank()
                ? new byte[0]
                : internalApiKey.getBytes(StandardCharsets.UTF_8);
    }

    String requireAdmin(HttpServletRequest request, HttpSession session) {
        if (session != null) {
            Object admin = session.getAttribute(AdminAuthController.ADMIN_SESSION_KEY);
            if (Boolean.TRUE.equals(session.getAttribute("admin_logged_in")) || admin != null) {
                if (session.getAttribute("admin_username") instanceof String username && !username.isBlank()) {
                    return username;
                }
                if (admin instanceof AdminResponse response) {
                    return response.getUsername();
                }
                if (admin instanceof String username && !username.isBlank()) {
                    return username;
                }
                return "admin";
            }
        }

        if (request != null && internalApiKey.length > 0) {
            String suppliedKey = request.getHeader("X-Admin-Auth");
            if (suppliedKey != null && MessageDigest.isEqual(internalApiKey, suppliedKey.getBytes(StandardCharsets.UTF_8))) {
                return "admin";
            }
        }

        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Yêu cầu quyền Quản trị viên");
    }
}
