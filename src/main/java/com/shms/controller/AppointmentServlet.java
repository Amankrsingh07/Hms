package com.shms.controller;

import com.shms.dao.AppointmentDao;
import com.shms.dao.AppointmentDao.DoctorOption;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet("/appointments")
public class AppointmentServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(AppointmentServlet.class.getName());
    private final AppointmentDao dao = new AppointmentDao();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!"PATIENT".equals(req.getSession().getAttribute("userRole"))) { resp.sendError(403); return; }
        load(req);
        req.getRequestDispatcher("/WEB-INF/views/patient/appointments.jsp").forward(req, resp);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!"PATIENT".equals(req.getSession().getAttribute("userRole"))) { resp.sendError(403); return; }
        req.setCharacterEncoding("UTF-8");
        try {
            long doctorId = Long.parseLong(req.getParameter("doctorId"));
            LocalDateTime startsAt = LocalDateTime.parse(req.getParameter("startsAt"));
            LocalDateTime earliest = LocalDateTime.now().plusMinutes(15);
            LocalDateTime latest = LocalDateTime.now().plusDays(90);
            if (startsAt.isBefore(earliest) || startsAt.isAfter(latest)) throw new IllegalArgumentException("Choose a time between 15 minutes and 90 days from now.");
            String reason = req.getParameter("reason");
            if (reason == null || reason.isBlank() || reason.length() > 1000) throw new IllegalArgumentException("Enter a short reason (up to 1000 characters).");
            dao.book((Long) req.getSession().getAttribute("userId"), doctorId, startsAt, reason.trim());
            req.getSession().setAttribute("flash", "Appointment request submitted. It is pending confirmation.");
            resp.sendRedirect(req.getContextPath() + "/appointments");
        } catch (IllegalArgumentException e) {
            renderError(req, resp, e.getMessage());
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "Appointment booking failed", e);
            String message = e.getMessage() != null && e.getMessage().startsWith("This doctor already")
                    ? e.getMessage() : "We could not book the appointment. Please try again later.";
            renderError(req, resp, message);
        }
    }

    private void load(HttpServletRequest req) throws ServletException {
        try {
            req.setAttribute("doctors", dao.listActiveDoctors());
            req.setAttribute("appointments", dao.listForPatientUser((Long) req.getSession().getAttribute("userId")));
        } catch (SQLException e) { throw new ServletException("Unable to load appointments", e); }
        String token = (String) req.getSession().getAttribute("csrfToken");
        if (token == null) { token = UUID.randomUUID().toString(); req.getSession().setAttribute("csrfToken", token); }
        req.setAttribute("csrfToken", token);
    }

    private void renderError(HttpServletRequest req, HttpServletResponse resp, String message) throws ServletException, IOException {
        req.setAttribute("error", message);
        load(req);
        req.getRequestDispatcher("/WEB-INF/views/patient/appointments.jsp").forward(req, resp);
    }
}
