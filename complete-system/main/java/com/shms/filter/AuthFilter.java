package com.shms.filter;

import com.shms.model.User;
import com.shms.model.UserRole;
import com.shms.dao.UserDao;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

@WebFilter(urlPatterns = {"/patient/*", "/doctor/*", "/admin/*", "/nurse", "/nurse/*", "/report/*", "/appointments/*", "/account/*"})
public class AuthFilter implements Filter {
    @Override
    public void init(FilterConfig filterConfig) {
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        // Role-specific login URLs share the same /admin, /doctor, and /patient
        // path prefixes as protected pages, so let the login servlet handle them.
        String servletPath = httpRequest.getServletPath();
        if ("/admin/login".equals(servletPath)
                || "/doctor/login".equals(servletPath)
                || "/patient/login".equals(servletPath)
                || "/nurse/login".equals(servletPath)) {
            chain.doFilter(request, response);
            return;
        }

        User user = (User) httpRequest.getSession().getAttribute("currentUser");

        if (user == null) {
            httpResponse.sendRedirect(httpRequest.getContextPath() + "/login");
            return;
        }

        if (user.getRole() == UserRole.DOCTOR) {
            try {
                if (!new UserDao().isActiveDoctor(user.getUserId())) {
                    httpRequest.getSession(false).invalidate();
                    httpResponse.sendRedirect(httpRequest.getContextPath() + "/doctor/login?inactive=1");
                    return;
                }
            } catch (java.sql.SQLException ex) {
                httpResponse.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Account status is temporarily unavailable.");
                return;
            }
        }
        if (user.getRole() == UserRole.NURSE || user.getRole() == UserRole.PARAMEDICAL) {
            try {
                if (!new UserDao().isActiveNursingStaff(user.getUserId())) {
                    httpRequest.getSession(false).invalidate();
                    httpResponse.sendRedirect(httpRequest.getContextPath() + "/nurse/login?inactive=1");
                    return;
                }
            } catch (java.sql.SQLException ex) {
                httpResponse.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Account status is temporarily unavailable.");
                return;
            }
        }

        String path = httpRequest.getRequestURI();
        if (path.contains("/nurse/") && user.getRole() == UserRole.ADMIN) {
            httpResponse.sendRedirect(httpRequest.getContextPath() + "/admin/portal?tab=nursing");
            return;
        }
        if (path.contains("/admin/") && user.getRole() != UserRole.ADMIN
                || path.contains("/doctor/") && user.getRole() != UserRole.DOCTOR
                || path.contains("/nurse/") && user.getRole() != UserRole.NURSE && user.getRole() != UserRole.PARAMEDICAL
                || path.contains("/patient/") && user.getRole() != UserRole.PATIENT) {
            String loginPath = path.contains("/admin/") ? "/admin/login"
                    : path.contains("/doctor/") ? "/doctor/login"
                    : path.contains("/nurse/") ? "/nurse/login"
                    : "/patient/login";
            httpRequest.getSession().setAttribute("roleMismatchNotice",
                    "Please sign in with the account type required for this portal.");
            httpResponse.sendRedirect(httpRequest.getContextPath() + loginPath + "?roleMismatch=1");
            return;
        }

        chain.doFilter(request, response);
    }

    @Override
    public void destroy() {
    }
}
