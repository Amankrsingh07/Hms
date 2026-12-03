package com.shms.controller;

import com.shms.dao.AppDao;
import com.shms.util.OtpDeliveryService;
import com.shms.util.PasswordUtil;
import com.shms.validation.InputValidator;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet("/password/forgot")
public class PasswordRecoveryServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(PasswordRecoveryServlet.class.getName());
    private static final Set<String> ROLES = Set.of("ADMIN", "DOCTOR", "PATIENT", "NURSE");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String RECOVERY_USER = "passwordRecoveryUserId";
    private static final String RECOVERY_ROLE = "passwordRecoveryRole";
    private final AppDao dao = new AppDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        request.setAttribute("requestedRole", safeRole(request.getParameter("role")));
        request.getRequestDispatcher("/WEB-INF/views/auth/forgot-password.jsp").forward(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String role = safeRole(request.getParameter("role"));
        try {
            if ("PATIENT".equals(role) || "DOCTOR".equals(role)) {
                boolean doctor = "DOCTOR".equals(role);
                String action = request.getParameter("action");
                if ("sendOtp".equals(action)) {
                    if (request.getSession(false) != null) {
                        request.getSession(false).removeAttribute(RECOVERY_USER);
                        request.getSession(false).removeAttribute(RECOVERY_ROLE);
                    }
                    String method = "phone";
                    String contactValue = request.getParameter("contact");
                    Map<String, Object> contact = doctor
                            ? dao.doctorRecoveryContact(contactValue)
                            : dao.patientRecoveryContact(contactValue);
                    if (contact != null) {
                        long userId = ((Number) contact.get("user_id")).longValue();
                        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
                        if (doctor) dao.storeDoctorPasswordOtp(userId, PasswordUtil.hash(code));
                        else dao.storePatientPasswordOtp(userId, PasswordUtil.hash(code));
                        try {
                            OtpDeliveryService.sendPasswordOtp(String.valueOf(contact.get("phone")), code);
                            request.getSession(true).setAttribute(RECOVERY_USER, userId);
                            request.getSession(true).setAttribute(RECOVERY_ROLE, role);
                        } catch (Exception deliveryError) {
                            if (doctor) dao.invalidateDoctorPasswordOtp(userId);
                            else dao.invalidatePatientPasswordOtp(userId);
                            LOG.log(Level.WARNING, "{0} recovery OTP delivery failed: {1}", new Object[]{role, deliveryError.getClass().getSimpleName()});
                        }
                    }
                    request.setAttribute("otpStage", true);
                    request.setAttribute("method", method);
                    request.setAttribute("contact", contactValue == null ? "" : contactValue.trim());
                    request.setAttribute("success", "If an active account matches these details, a verification code has been sent to the selected registered contact. It expires in 10 minutes.");
                } else if ("verifyOtp".equals(action)) {
                    request.setAttribute("otpStage", true);
                    request.setAttribute("method", "phone");
                    request.setAttribute("contact", request.getParameter("contact") == null ? "" : request.getParameter("contact"));
                    var session = request.getSession(false);
                    Object recoveryUser = session == null ? null : session.getAttribute(RECOVERY_USER);
                    Object recoveryRole = session == null ? null : session.getAttribute(RECOVERY_ROLE);
                    String next = request.getParameter("newPassword");
                    if (recoveryUser == null || !role.equals(recoveryRole)) throw new IllegalArgumentException("Request a new verification code before resetting your password.");
                    if (!InputValidator.isStrongPassword(next)) throw new IllegalArgumentException("New password must be at least 8 characters and include uppercase, lowercase, and a number.");
                    if (!next.equals(request.getParameter("confirmPassword"))) throw new IllegalArgumentException("New password and confirmation do not match.");
                    boolean changed = doctor
                            ? dao.verifyDoctorPasswordOtpAndUpdate(((Number) recoveryUser).longValue(), request.getParameter("otp"), PasswordUtil.hash(next))
                            : dao.verifyPatientRecoveryOtpAndUpdate(((Number) recoveryUser).longValue(), request.getParameter("otp"), PasswordUtil.hash(next));
                    if (!changed) throw new IllegalArgumentException("The code is incorrect, expired, or has reached the 5-attempt limit. Request a new code and try again.");
                    session.removeAttribute(RECOVERY_USER);
                    session.removeAttribute(RECOVERY_ROLE);
                    request.setAttribute("otpStage", false);
                    request.setAttribute("success", "Your password has been reset. You can now sign in with your new password.");
                } else {
                    throw new IllegalArgumentException("Request a verification code to your registered mobile number.");
                }
            } else {
                throw new IllegalArgumentException("Password recovery by verification code is available for Patient and Doctor accounts. Please contact system support for this account type.");
            }
        } catch (IllegalArgumentException ex) {
            request.setAttribute("error", ex.getMessage());
        } catch (SQLException ex) {
            LOG.log(Level.WARNING, "Password reset request failed", ex);
            request.setAttribute("error", "Password reset is temporarily unavailable. Please try again later.");
        }
        request.setAttribute("requestedRole", role);
        request.getRequestDispatcher("/WEB-INF/views/auth/forgot-password.jsp").forward(request, response);
    }

    private String safeRole(String role) {
        String normalized = role == null ? "" : role.trim().toUpperCase();
        return ROLES.contains(normalized) ? normalized : "PATIENT";
    }
}
