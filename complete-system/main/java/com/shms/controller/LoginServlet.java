package com.shms.controller;

import com.shms.model.User;
import com.shms.service.AuthService;
import com.shms.util.CsrfTokens;
import com.shms.util.EmailNotificationService;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet(urlPatterns = {"/login", "/admin/login", "/doctor/login", "/patient/login", "/nurse/login"})
public class LoginServlet extends HttpServlet {
    private static final Logger LOGGER = Logger.getLogger(LoginServlet.class.getName());
    private final AuthService authService = new AuthService();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        request.setAttribute("selectedRole", roleFromPath(request.getServletPath()));
        if ("1".equals(request.getParameter("roleMismatch"))) {
            Object notice = request.getSession().getAttribute("roleMismatchNotice");
            if (notice != null) {
                request.setAttribute("roleMismatchNotice", notice);
                request.getSession().removeAttribute("roleMismatchNotice");
            }
        }
        request.getRequestDispatcher("/WEB-INF/views/auth/login.jsp").forward(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String email = request.getParameter("email");
        String password = request.getParameter("password");
        String selectedRole = roleFromPath(request.getServletPath());
        request.setAttribute("selectedRole", selectedRole);

        try {
            Optional<User> user = authService.login(email, password);
            if (user.isEmpty()) {
                request.setAttribute("error", "Invalid email or password.");
                request.getRequestDispatcher("/WEB-INF/views/auth/login.jsp").forward(request, response);
                return;
            }
            if (!"ANY".equals(selectedRole) && !user.get().getRole().name().equals(selectedRole)
                    && !("NURSE".equals(selectedRole) && user.get().getRole() == com.shms.model.UserRole.PARAMEDICAL)) {
                request.setAttribute("error", "Please use the correct login page for your role.");
                request.getRequestDispatcher("/WEB-INF/views/auth/login.jsp").forward(request, response);
                return;
            }

            request.changeSessionId();
            request.getSession(true).setAttribute("currentUser", user.get());
            if (user.get().getRole() == com.shms.model.UserRole.PATIENT) {
                try { EmailNotificationService.login(user.get().getFullName(), user.get().getEmail()); }
                catch (Exception mailError) { LOGGER.log(Level.WARNING, "Patient login succeeded, but sign-in email could not be sent", mailError); }
            }
            CsrfTokens.rotate(request);
            switch (user.get().getRole()) {
                case ADMIN:
                    response.sendRedirect(request.getContextPath() + "/admin/dashboard");
                    break;
                case DOCTOR:
                    response.sendRedirect(request.getContextPath() + "/doctor/dashboard");
                    break;
                case NURSE:
                case PARAMEDICAL:
                    response.sendRedirect(request.getContextPath() + "/nurse/portal");
                    break;
                default:
                    response.sendRedirect(request.getContextPath() + "/patient/dashboard");
                    break;
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Login failed while accessing the database", e);
            request.setAttribute("error", "Login is temporarily unavailable. Please try again later.");
            request.getRequestDispatcher("/WEB-INF/views/auth/login.jsp").forward(request, response);
        }
    }

    private String roleFromPath(String path) {
        if (path == null) {
            return "ANY";
        }
        if (path.startsWith("/admin/")) {
            return "ADMIN";
        }
        if (path.startsWith("/doctor/")) {
            return "DOCTOR";
        }
        if (path.startsWith("/patient/")) {
            return "PATIENT";
        }
        if (path.startsWith("/nurse/")) {
            return "NURSE";
        }
        return "ANY";
    }
}
