package com.shms.controller;

import com.shms.dao.UserDao;
import com.shms.model.User;
import com.shms.util.PasswordUtil;
import com.shms.validation.InputValidator;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;

@WebServlet("/account/password")
public class PasswordChangeServlet extends HttpServlet {
    private final UserDao userDao = new UserDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        User user = request.getSession(false) == null ? null : (User) request.getSession(false).getAttribute("currentUser");
        if (user == null) {
            response.sendRedirect(request.getContextPath() + "/login");
            return;
        }
        request.setAttribute("userEmail", user.getEmail());
        request.setAttribute("portalPath", portalPath(user));
        request.getRequestDispatcher("/WEB-INF/views/auth/change-password.jsp").forward(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        User user = request.getSession(false) == null ? null : (User) request.getSession(false).getAttribute("currentUser");
        if (user == null) { response.sendRedirect(request.getContextPath() + "/login"); return; }
        request.setAttribute("userEmail", user.getEmail());
        request.setAttribute("portalPath", portalPath(user));
        String current = request.getParameter("currentPassword");
        String next = request.getParameter("newPassword");
        String confirm = request.getParameter("confirmPassword");
        try {
            if (current == null || !PasswordUtil.matches(current, user.getPasswordHash())) throw new IllegalArgumentException("Current password is incorrect.");
            if (!InputValidator.isStrongPassword(next)) throw new IllegalArgumentException("New password must be at least 8 characters and include uppercase, lowercase, and a number.");
            if (!next.equals(confirm)) throw new IllegalArgumentException("New password and confirmation do not match.");
            if (PasswordUtil.matches(next, user.getPasswordHash())) throw new IllegalArgumentException("Choose a new password different from your current password.");
            String hash = PasswordUtil.hash(next);
            userDao.updatePasswordHash(user.getUserId(), hash);
            user.setPasswordHash(hash);
            user.setMustChangePassword(false);
            request.setAttribute("success", "Password updated. Use your new password the next time you sign in.");
        } catch (IllegalArgumentException ex) {
            request.setAttribute("error", ex.getMessage());
        } catch (SQLException ex) {
            throw new ServletException("Could not update password.", ex);
        }
        request.getRequestDispatcher("/WEB-INF/views/auth/change-password.jsp").forward(request, response);
    }

    private String portalPath(User user) {
        return switch (user.getRole()) {
            case ADMIN -> "/admin/portal";
            case DOCTOR -> "/doctor/portal";
            case NURSE, PARAMEDICAL -> "/nurse/portal";
            case PATIENT -> "/patient/portal";
        };
    }
}
