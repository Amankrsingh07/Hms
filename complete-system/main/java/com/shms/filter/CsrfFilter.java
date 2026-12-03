package com.shms.filter;

import com.shms.util.CsrfTokens;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@WebFilter(urlPatterns = {"/login", "/admin/login", "/doctor/login", "/patient/login", "/nurse/login", "/register", "/register/*", "/password/forgot", "/account/password", "/logout", "/admin/portal", "/doctor/portal", "/patient/portal", "/nurse/portal"})
public class CsrfFilter implements Filter {
    @Override public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        String expected = CsrfTokens.ensure(req);
        req.setAttribute("csrfToken", expected);
        if (!"GET".equalsIgnoreCase(req.getMethod()) && !"HEAD".equalsIgnoreCase(req.getMethod()) && !"OPTIONS".equalsIgnoreCase(req.getMethod())) {
            HttpSession session = req.getSession(false);
            String submitted = req.getParameter("csrfToken");
            if (session == null || submitted == null || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
                resp.sendError(HttpServletResponse.SC_FORBIDDEN, "The form expired. Reload the page and try again.");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
