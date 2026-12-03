package com.shms.controller;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

@WebServlet(urlPatterns = {"/patient/dashboard", "/doctor/dashboard", "/admin/dashboard", "/nurse/dashboard"})
public class DashboardServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String path = request.getServletPath();
        if (path.startsWith("/admin")) {
            response.sendRedirect(request.getContextPath() + "/admin/portal");
        } else if (path.startsWith("/doctor")) {
            response.sendRedirect(request.getContextPath() + "/doctor/portal");
        } else if (path.startsWith("/nurse")) {
            response.sendRedirect(request.getContextPath() + "/nurse/portal");
        } else {
            response.sendRedirect(request.getContextPath() + "/patient/portal");
        }
    }
}
