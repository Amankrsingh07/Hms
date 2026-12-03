package com.shms.controller;

import com.shms.service.TriageService;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet("/triage")
public class TriageServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(TriageServlet.class.getName());
    private final TriageService triage = new TriageService();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!"PATIENT".equals(req.getSession(false).getAttribute("userRole"))) { resp.sendError(403); return; }
        String token = (String) req.getSession().getAttribute("csrfToken");
        if (token == null) { token = UUID.randomUUID().toString(); req.getSession().setAttribute("csrfToken", token); }
        req.setAttribute("csrfToken", token);
        req.getRequestDispatcher("/WEB-INF/views/patient/triage.jsp").forward(req, resp);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!"PATIENT".equals(req.getSession(false).getAttribute("userRole"))) { resp.sendError(403); return; }
        req.setCharacterEncoding("UTF-8");
        try {
            int severity = Integer.parseInt(req.getParameter("severity"));
            Set<String> flags = Set.copyOf(Arrays.asList(req.getParameterValues("warningSigns") == null ? new String[0] : req.getParameterValues("warningSigns")));
            var userId = (Long) req.getSession(false).getAttribute("userId");
            req.setAttribute("result", triage.save(userId, req.getParameter("symptoms"), req.getParameter("duration"), severity, flags));
        } catch (IllegalArgumentException e) {
            req.setAttribute("error", e instanceof NumberFormatException ? "Select a valid symptom severity." : e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "Triage assessment could not be saved", e);
            req.setAttribute("error", "We could not save this assessment. Please try again later.");
        }
        String token = (String) req.getSession().getAttribute("csrfToken");
        req.setAttribute("csrfToken", token);
        req.getRequestDispatcher("/WEB-INF/views/patient/triage.jsp").forward(req, resp);
    }
}


