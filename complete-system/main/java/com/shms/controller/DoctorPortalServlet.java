package com.shms.controller;

import com.shms.dao.AppDao;
import com.shms.model.User;
import com.shms.service.ConsultationInput;
import com.shms.util.EmailNotificationService;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet("/doctor/portal")
public class DoctorPortalServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(DoctorPortalServlet.class.getName());
    private final AppDao dao = new AppDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        load(request, response, null);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        User user = (User) request.getSession().getAttribute("currentUser");
        String action = request.getParameter("action");
        try {
            if ("availability".equals(action)) {
                var affected = "On Leave".equalsIgnoreCase(request.getParameter("availability")) ? dao.upcomingAppointmentsForDoctor(user.getUserId()) : java.util.List.<java.util.Map<String,Object>>of();
                dao.setDoctorAvailability(user.getUserId(), request.getParameter("availability"));
                for (var appointment : affected) try {
                    EmailNotificationService.doctorUnavailable(String.valueOf(appointment.get("patient_email")), String.valueOf(appointment.get("patient_name")),
                            (java.time.LocalDateTime) appointment.get("appointment_time"), user.getFullName());
                } catch (Exception mailError) { LOG.log(Level.WARNING, "Doctor absence saved, but patient notice email could not be sent", mailError); }
            } else if ("checkIn".equals(action) || "checkOut".equals(action)) {
                dao.recordNursingAttendance(user.getUserId(), action, request.getParameter("latitude"), request.getParameter("longitude"), request.getParameter("accuracy"));
                var attendance = dao.doctorAttendanceEmailDetails(user.getUserId());
                if (attendance != null) try {
                    EmailNotificationService.doctorAttendance(String.valueOf(attendance.get("email")),
                            String.valueOf(attendance.get("full_name")), action, attendance);
                } catch (Exception mailError) {
                    LOG.log(Level.WARNING, "Doctor attendance saved, but confirmation email could not be sent", mailError);
                }
            } else if ("status".equals(action)) {
                long appointmentId = Long.parseLong(request.getParameter("appointmentId"));
                String nextStatus = request.getParameter("status");
                var appointment = "CANCELLED".equalsIgnoreCase(nextStatus) ? dao.appointmentEmailDetails(appointmentId) : null;
                dao.updateAppointmentStatusForDoctor(user.getUserId(), appointmentId, nextStatus);
                if (appointment != null && !"CANCELLED".equalsIgnoreCase(String.valueOf(appointment.get("appointment_status"))))
                    sendCancellationNotice(appointment, "cancelled by your doctor");
            } else if ("deleteAppointment".equals(action)) {
                long appointmentId = Long.parseLong(request.getParameter("appointmentId"));
                var appointment = dao.appointmentEmailDetails(appointmentId);
                dao.deleteAppointmentForDoctor(user.getUserId(), appointmentId);
                sendCancellationNotice(appointment, "cancelled by your doctor");
            } else if ("record".equals(action)) {
                long appointmentId = Long.parseLong(request.getParameter("appointmentId"));
                dao.createMedicalRecordForAppointment(user.getUserId(), appointmentId,
                        request.getParameter("diagnosis"), consultationNotes(request), request.getParameter("prescriptionNotes"),
                        request.getParameter("medicineName"), request.getParameter("dosage"), request.getParameter("frequency"),
                        request.getParameter("duration"), request.getParameter("instructions"));
                var report = dao.medicalRecordEmailDetails(appointmentId);
                sendMedicalReport(report);
            } else if ("updateRecord".equals(action)) {
                long recordId = Long.parseLong(request.getParameter("recordId"));
                dao.updateMedicalRecordForDoctor(user.getUserId(), recordId, request.getParameter("diagnosis"), request.getParameter("treatmentNotes"));
                sendMedicalReport(dao.medicalRecordEmailDetailsByRecord(recordId, user.getUserId()));
            } else if ("deleteRecord".equals(action)) {
                dao.deleteMedicalRecordForDoctor(user.getUserId(), Long.parseLong(request.getParameter("recordId")));
            } else if ("updatePrescription".equals(action)) {
                long prescriptionId = Long.parseLong(request.getParameter("prescriptionId"));
                dao.updatePrescriptionForDoctor(user.getUserId(), prescriptionId, request.getParameter("prescriptionNotes"),
                        request.getParameter("medicineName"), request.getParameter("dosage"), request.getParameter("frequency"), request.getParameter("duration"), request.getParameter("instructions"));
                sendMedicalReport(dao.medicalRecordEmailDetailsByPrescription(prescriptionId, user.getUserId()));
            } else if ("deletePrescription".equals(action)) {
                dao.deletePrescriptionForDoctor(user.getUserId(), Long.parseLong(request.getParameter("prescriptionId")));
            } else if ("editReport".equals(action)) {
                String fileName = request.getParameter("fileName");
                String analysisSummary = request.getParameter("analysisSummary");
                dao.updateReportForDoctor(Long.parseLong(request.getParameter("reportId")), user.getUserId(), fileName, analysisSummary);
            } else if ("deleteReport".equals(action)) {
                String stored = dao.deleteReportForDoctor(Long.parseLong(request.getParameter("reportId")), user.getUserId());
                if (stored != null && stored.matches("[0-9a-fA-F-]{36}\\.(pdf|jpg|png)")) {
                    String configured = System.getenv("SHMS_REPORT_DIR");
                    Path dir = Path.of(configured == null || configured.isBlank()
                            ? Path.of(System.getProperty("user.home"), "shms-private-reports").toString() : configured).toAbsolutePath().normalize();
                    Path file = dir.resolve(stored).normalize();
                    if (file.getParent().equals(dir)) Files.deleteIfExists(file);
                }
            } else {
                throw new IllegalArgumentException("Unsupported doctor portal action.");
            }
            response.sendRedirect(request.getContextPath() + "/doctor/portal?tab=" + safeTab(request.getParameter("tab")) + "&success=1");
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Doctor action failed", ex);
            load(request, response, ex instanceof IllegalArgumentException ? ex.getMessage() : "We could not complete that request. Please check your entries and try again.");
        }
    }

    private void sendCancellationNotice(java.util.Map<String, Object> appointment, String event) {
        if (appointment == null) return;
        try { EmailNotificationService.appointment(String.valueOf(appointment.get("patient_email")),
                String.valueOf(appointment.get("patient_name")), event,
                (java.time.LocalDateTime) appointment.get("appointment_time"), String.valueOf(appointment.get("doctor_name"))); }
        catch (Exception mailError) { LOG.log(Level.WARNING, "Appointment cancellation saved, but patient email could not be sent", mailError); }
    }

    private void sendMedicalReport(java.util.Map<String, Object> report) {
        if (report == null) return;
        try { EmailNotificationService.reportSaved(String.valueOf(report.get("patient_email")),
                String.valueOf(report.get("patient_name")), String.valueOf(report.get("doctor_name")), report); }
        catch (Exception mailError) { LOG.log(Level.WARNING, "Medical report saved, but patient email/PDF could not be sent", mailError); }
    }

    private void load(HttpServletRequest request, HttpServletResponse response, String error) throws ServletException, IOException {
        User user = (User) request.getSession().getAttribute("currentUser");
        try {
            request.setAttribute("appointments", dao.appointmentsForDoctor(user.getUserId()));
            request.setAttribute("patientAssessments", dao.consentedAssessmentsForDoctor(user.getUserId()));
            request.setAttribute("clinicalRecords", dao.clinicalRecordsForDoctor(user.getUserId()));
            request.setAttribute("patients", dao.patientsForDoctor(user.getUserId()));
            request.setAttribute("reports", dao.reportsForDoctor(user.getUserId()));
            request.setAttribute("doctorAvailability", dao.doctorAvailabilityForUser(user.getUserId()));
            request.setAttribute("myAttendance", dao.attendanceForStaff(user.getUserId()));
            request.setAttribute("error", error);
            request.getRequestDispatcher("/WEB-INF/views/doctor/portal.jsp").forward(request, response);
        } catch (SQLException ex) {
            throw new ServletException(ex);
        }
    }

    private String safeTab(String tab) {
        return tab == null || tab.isBlank() ? "dashboard" : tab;
    }

    private String consultationNotes(HttpServletRequest request) {
        return ConsultationInput.notes(request.getParameter("treatmentNotes"));
    }
}
