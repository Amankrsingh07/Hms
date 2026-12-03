package com.shms.util;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.UUID;

public final class CsrfTokens {
    private CsrfTokens() { }

    public static String ensure(HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        String token = (String) session.getAttribute("csrfToken");
        if (token == null || token.isBlank()) {
            token = UUID.randomUUID().toString();
            session.setAttribute("csrfToken", token);
        }
        return token;
    }

    public static String rotate(HttpServletRequest request) {
        String token = UUID.randomUUID().toString();
        request.getSession(true).setAttribute("csrfToken", token);
        return token;
    }
}
