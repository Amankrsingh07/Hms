package com.shms.controller;

import com.shms.model.User;
import com.shms.service.AuthService;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet(urlPatterns = {"/login", "/register"})
public class AuthServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(AuthServlet.class.getName());
    private final AuthService auth = new AuthService();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.setAttribute("csrfToken", csrf(req));
        String page = req.getServletPath().equals("/register") ? "/WEB-INF/views/auth/register.jsp" : "/WEB-INF/views/auth/login.jsp";
        req.getRequestDispatcher(page).forward(req, resp);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        if (req.getServletPath().equals("/register")) {
            register(req, resp);
        } else {
            login(req, resp);
        }
    }

    private void register(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        try {
            auth.registerPatient(req.getParameter("email"), req.getParameter("password"), req.getParameter("firstName"), req.getParameter("lastName"));
            req.getSession().setAttribute("flash", "Account created. Sign in to continue.");
            resp.sendRedirect(req.getContextPath() + "/login");
        } catch (IllegalArgumentException e) {
            show(req, resp, "/WEB-INF/views/auth/register.jsp", e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "Patient registration failed", e);
            show(req, resp, "/WEB-INF/views/auth/register.jsp", "We could not create your account. Check the details or try again later.");
        }
    }

    private void login(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        try {
            User user = auth.login(req.getParameter("email"), req.getParameter("password"));
            if (user == null) {
                show(req, resp, "/WEB-INF/views/auth/login.jsp", "Email or password is incorrect.");
                return;
            }
            req.changeSessionId();
            req.getSession().setAttribute("userId", user.id());
            req.getSession().setAttribute("userEmail", user.email());
            req.getSession().setAttribute("userRole", user.role().name());
            req.getSession().setAttribute("csrfToken", UUID.randomUUID().toString());
            resp.sendRedirect(req.getContextPath() + "/dashboard");
        } catch (SQLException e) {
            LOG.log(Level.SEVERE, "Authentication service unavailable", e);
            show(req, resp, "/WEB-INF/views/auth/login.jsp", "Sign-in is temporarily unavailable. Please try again later.");
        }
    }

    private String csrf(HttpServletRequest req) {
        var session = req.getSession();
        String token = (String) session.getAttribute("csrfToken");
        if (token == null) { token = UUID.randomUUID().toString(); session.setAttribute("csrfToken", token); }
        return token;
    }

    private void show(HttpServletRequest req, HttpServletResponse resp, String page, String error) throws ServletException, IOException {
        req.setAttribute("error", error);
        req.setAttribute("csrfToken", csrf(req));
        req.getRequestDispatcher(page).forward(req, resp);
    }
}


