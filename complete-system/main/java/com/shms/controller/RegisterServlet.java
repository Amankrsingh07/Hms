package com.shms.controller;

import com.shms.dao.AppDao;
import com.shms.service.AuthService;
import com.shms.util.EmailNotificationService;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet(urlPatterns = {"/register", "/register/doctor", "/register/nurse"})
public class RegisterServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(RegisterServlet.class.getName());
    private final AuthService authService = new AuthService();
    private final AppDao dao = new AppDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        boolean doctorRegistration = "/register/doctor".equals(request.getServletPath());
        boolean nurseRegistration = "/register/nurse".equals(request.getServletPath());
        request.setAttribute("registrationRole", doctorRegistration ? "DOCTOR" : nurseRegistration ? "NURSE" : "PATIENT");
        if (doctorRegistration || nurseRegistration) {
            try { request.setAttribute("departments", dao.departments()); }
            catch (SQLException ex) { throw new ServletException(ex); }
        }
        request.getRequestDispatcher("/WEB-INF/views/auth/register.jsp").forward(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        try {
            if ("/register/doctor".equals(request.getServletPath())) {
                String departmentSelection = request.getParameter("departmentId");
                String newDepartmentName = "other".equals(departmentSelection) ? request.getParameter("newDepartmentName") : null;
                if ("other".equals(departmentSelection) && (newDepartmentName == null || newDepartmentName.isBlank())) {
                    throw new IllegalArgumentException("Enter a department name.");
                }
                dao.createPendingDoctor(request.getParameter("fullName"), request.getParameter("email"), request.getParameter("phone"),
                        request.getParameter("password"), "other".equals(departmentSelection) ? 0 : parseLong(departmentSelection), newDepartmentName,
                        request.getParameter("specialization"), request.getParameter("qualification"));
                request.setAttribute("selectedRole", "DOCTOR");
                request.setAttribute("success", "Your doctor registration has been submitted. You can sign in after Admin approval.");
                request.getRequestDispatcher("/WEB-INF/views/auth/login.jsp").forward(request, response);
            } else if ("/register/nurse".equals(request.getServletPath())) {
                String departmentSelection = request.getParameter("departmentId");
                String newDepartmentName = "other".equals(departmentSelection) ? request.getParameter("newDepartmentName") : null;
                dao.createNursingStaff(request.getParameter("fullName"), request.getParameter("email"), request.getParameter("phone"),
                        request.getParameter("password"), request.getParameter("staffType"), request.getParameter("designation"),
                        "other".equals(departmentSelection) ? 0 : parseLong(departmentSelection), newDepartmentName, request.getParameter("shift"));
                request.setAttribute("selectedRole", "NURSE");
                request.setAttribute("success", "Your nursing staff registration has been submitted. You can sign in after Admin approval.");
                request.getRequestDispatcher("/WEB-INF/views/auth/login.jsp").forward(request, response);
            } else {
                authService.registerPatient(request.getParameter("fullName"), request.getParameter("email"), request.getParameter("phone"), request.getParameter("password"));
                try { EmailNotificationService.registration(request.getParameter("fullName"), request.getParameter("email"), request.getParameter("phone")); }
                catch (Exception mailError) { LOG.log(Level.WARNING, "Registration saved, but confirmation email could not be sent", mailError); }
                request.setAttribute("success", "Registration successful. Please log in.");
                request.getRequestDispatcher("/WEB-INF/views/auth/login.jsp").forward(request, response);
            }
        } catch (IllegalArgumentException e) {
            request.setAttribute("error", e.getMessage());
            forwardRegistrationForm(request, response);
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "Account registration failed", e);
            if (e.getErrorCode() == 1062) {
                request.setAttribute("error", "This email is already registered. Please use another email or sign in.");
            } else if (e.getErrorCode() == 1265 || e.getErrorCode() == 1264 || e.getErrorCode() == 1366) {
                request.setAttribute("error", "Registration setup is incomplete. Please ask the administrator to apply the latest database migration, then try again.");
            } else {
                request.setAttribute("error", "Registration could not be saved because of a database error. Please try again later or contact the administrator.");
            }
            forwardRegistrationForm(request, response);
        }
    }

    private void forwardRegistrationForm(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        boolean doctorRegistration = "/register/doctor".equals(request.getServletPath());
        boolean nurseRegistration = "/register/nurse".equals(request.getServletPath());
        request.setAttribute("registrationRole", doctorRegistration ? "DOCTOR" : nurseRegistration ? "NURSE" : "PATIENT");
        if (doctorRegistration || nurseRegistration) {
            try { request.setAttribute("departments", dao.departments()); }
            catch (SQLException ex) { throw new ServletException(ex); }
        }
        request.getRequestDispatcher("/WEB-INF/views/auth/register.jsp").forward(request, response);
    }

    private long parseLong(String value) {
        try { return value == null || value.isBlank() ? 0 : Long.parseLong(value); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("Choose a valid department."); }
    }
}
