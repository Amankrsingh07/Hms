package com.shms.controller;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;

@WebServlet("/dashboard")
public class DashboardServlet extends HttpServlet {
    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        var session = req.getSession();
        String token = (String) session.getAttribute("csrfToken");
        if (token == null) { token = UUID.randomUUID().toString(); session.setAttribute("csrfToken", token); }
        req.setAttribute("csrfToken", token);
        req.getRequestDispatcher("/WEB-INF/views/shared/dashboard.jsp").forward(req, resp);
    }
}


