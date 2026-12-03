package com.shms.controller;

import com.shms.dao.AppDao;
import com.shms.model.User;
import com.shms.model.UserRole;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

public class NursingPortalServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(NursingPortalServlet.class.getName());
    private final AppDao dao = new AppDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException { load(request, response, null); }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        User user = (User) request.getSession().getAttribute("currentUser");
        if (!isNursingStaff(user)) { response.sendError(HttpServletResponse.SC_FORBIDDEN); return; }
        try {
            String action = request.getParameter("action");
            if ("availability".equals(action)) {
                dao.setNursingAvailability(user.getUserId(), request.getParameter("availability"));
            } else if ("checkIn".equals(action) || "checkOut".equals(action)) {
                dao.recordNursingAttendance(user.getUserId(), action, request.getParameter("latitude"), request.getParameter("longitude"), request.getParameter("accuracy"));
            } else if ("staffDetails".equals(action)) {
                dao.setNursingAssignment(user.getUserId(), parseLong(request.getParameter("departmentId")), request.getParameter("shift"));
            } else if ("addDetails".equals(action)) {
                dao.addNursingDetails(user.getUserId(), Long.parseLong(request.getParameter("admissionId")), request.getParameter("temperature"), request.getParameter("pulse"), request.getParameter("bloodPressure"), request.getParameter("oxygen"), request.getParameter("careDetails"));
            } else if ("editDetails".equals(action)) {
                dao.editNursingDetails(user.getUserId(), parseLong(request.getParameter("nursingNoteId")), request.getParameter("temperature"), request.getParameter("pulse"), request.getParameter("bloodPressure"), request.getParameter("oxygen"), request.getParameter("careDetails"));
            } else throw new IllegalArgumentException("Unsupported nursing action.");
            response.sendRedirect(request.getContextPath() + "/nurse/portal?tab=" + safeTab(request.getParameter("tab")) + "&success=1");
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Nursing portal action failed", ex);
            load(request, response, ex instanceof IllegalArgumentException ? ex.getMessage() : "We could not save the nursing details. Please try again.");
        }
    }

    private void load(HttpServletRequest request, HttpServletResponse response, String error) throws ServletException, IOException {
        User user = (User) request.getSession().getAttribute("currentUser");
        if (!isNursingStaff(user)) { response.sendError(HttpServletResponse.SC_FORBIDDEN); return; }
        try {
            request.setAttribute("admissions", dao.assignedAdmissionsForStaff(user.getUserId()));
            request.setAttribute("nursingNotes", dao.nursingNotesForStaff(user.getUserId()));
            request.setAttribute("nursingStaff", dao.activeNursingStaff());
            request.setAttribute("departments", dao.departments());
            request.setAttribute("myAttendance", dao.attendanceForStaff(user.getUserId()));
            request.setAttribute("myNursingProfile", dao.nursingStaffProfile(user.getUserId()));
            String tab = request.getParameter("tab");
            if (tab == null || !java.util.Set.of("dashboard", "patients", "records", "staff", "attendance").contains(tab)) tab = "dashboard";
            request.setAttribute("tab", tab);
            request.setAttribute("error", error);
            request.getRequestDispatcher("/WEB-INF/views/nurse/portal.jsp").forward(request, response);
        } catch (SQLException ex) { throw new ServletException(ex); }
    }

    private boolean isNursingStaff(User user) {
        return user != null && (user.getRole() == UserRole.NURSE || user.getRole() == UserRole.PARAMEDICAL);
    }

    private long parseLong(String value) {
        try { return value == null || value.isBlank() ? 0 : Long.parseLong(value); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("Choose a valid nursing staff account."); }
    }

    private String safeTab(String tab) {
        return tab != null && java.util.Set.of("dashboard", "patients", "records", "staff", "attendance").contains(tab) ? tab : "dashboard";
    }
}
