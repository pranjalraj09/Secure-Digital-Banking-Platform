package com.fincore.nexus.security;

import jakarta.servlet.http.HttpServletRequest;

public final class LocalRequest {

    private LocalRequest() {
    }

    public static boolean isLoopback(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return "127.0.0.1".equals(address) || "::1".equals(address) || "0:0:0:0:0:0:0:1".equals(address);
    }
}
