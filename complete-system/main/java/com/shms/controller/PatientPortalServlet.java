package com.shms.controller;

import com.shms.ai.ChatbotService;
import com.shms.ai.RuleBasedChatbotService;
import com.shms.dao.AppDao;
import com.shms.model.User;
import com.shms.service.ReportAnalysisService;
import com.shms.service.TriageService;
import com.shms.service.DoctorRecommendationService;
import com.shms.util.EmailNotificationService;
import com.shms.util.MedicalReportPdf;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

@MultipartConfig(maxFileSize = 10 * 1024 * 1024)
@WebServlet("/patient/portal")
public class PatientPortalServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(PatientPortalServlet.class.getName());
    private final AppDao dao = new AppDao();
    private final ChatbotService chatbot = new RuleBasedChatbotService();
    private final TriageService triageService = new TriageService();
    private final DoctorRecommendationService recommendationService = new DoctorRecommendationService();
    private final ReportAnalysisService reportAnalysis = new ReportAnalysisService();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        if ("slots".equals(request.getParameter("ajax"))) {
            User current=(User)request.getSession(false).getAttribute("currentUser");
            if(current==null||current.getRole()!=com.shms.model.UserRole.PATIENT){response.sendError(403);return;}
            try {
                long doctorId=Long.parseLong(request.getParameter("doctorId")); LocalDate date=LocalDate.parse(request.getParameter("date"));
                response.setContentType("application/json;charset=UTF-8"); response.setHeader("Cache-Control","no-store");
                response.getWriter().write("["+String.join(",",dao.availableAppointmentSlots(doctorId,date).stream().map(t->"\""+t.toString()+"\"").toList())+"]");
            } catch(Exception ex){response.sendError(400,"Invalid slot request.");} return;
        }
        if (request.getParameter("export") != null) {
            exportPatientData(request, response);
            return;
        }
        load(request, response, null);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        User user = (User) request.getSession().getAttribute("currentUser");
        String action = request.getParameter("action");
        try {
            long patientId = dao.patientIdByUser(user.getUserId());
            if ("profile".equals(action)) {
                String fullName = request.getParameter("fullName");
                String email = request.getParameter("email");
                dao.updatePatientProfile(user.getUserId(), fullName, email, request.getParameter("phone"), request.getParameter("dateOfBirth"), request.getParameter("gender"), request.getParameter("bloodGroup"), request.getParameter("address"), request.getParameter("emergencyContact"));
                user.setFullName(fullName.trim());
                user.setEmail(email.trim().toLowerCase());
                user.setPhone(request.getParameter("phone"));
            } else if ("appointment".equals(action)) {
                LocalDateTime requestedTime = parseAppointmentTime(request);
                AppDao.AppointmentBooking booking = dao.bookAppointment(patientId, Long.parseLong(request.getParameter("doctorId")), requestedTime, request.getParameter("reason"), request.getParameter("requestKey"));
                if (!booking.waitlisted()) notifyAppointment(user, booking.appointmentId(), "booked");
                setWaitlistNotice(request, requestedTime, booking.waitlisted());
            } else if ("cancelAppointment".equals(action)) {
                dao.requestAppointmentCancellation(user.getUserId(), Long.parseLong(request.getParameter("appointmentId")), request.getParameter("reason"));
                notifyAppointment(user, Long.parseLong(request.getParameter("appointmentId")), "cancellation request received");
                request.getSession().setAttribute("appointmentNotice", "Cancellation request submitted. Your appointment remains booked until an Admin reviews it.");
            } else if ("rescheduleAppointment".equals(action)) {
                LocalDateTime requestedTime = parseAppointmentTime(request);
                boolean waitlisted = dao.rescheduleAppointmentForPatient(user.getUserId(), Long.parseLong(request.getParameter("appointmentId")), Long.parseLong(request.getParameter("doctorId")), requestedTime, request.getParameter("reason"));
                notifyAppointment(user, Long.parseLong(request.getParameter("appointmentId")), waitlisted ? "reschedule requested and waitlisted" : "rescheduled");
                setWaitlistNotice(request, requestedTime, waitlisted);
            } else if ("chat".equals(action)) {
                String message = request.getParameter("message");
                if (message == null || message.isBlank() || message.length() > 1000) throw new IllegalArgumentException("Enter a question up to 1,000 characters.");
                dao.saveChat(user.getUserId(), message.trim(), patientAwareReply(message.trim(), user.getUserId()));
            } else if ("editChat".equals(action)) {
                String message = request.getParameter("message");
                if (message == null || message.isBlank() || message.length() > 1000) throw new IllegalArgumentException("Enter a question up to 1,000 characters.");
                dao.updateChat(user.getUserId(), Long.parseLong(request.getParameter("conversationId")), message.trim(), patientAwareReply(message.trim(), user.getUserId()));
            } else if ("deleteChat".equals(action)) {
                dao.deleteChat(user.getUserId(), Long.parseLong(request.getParameter("conversationId")));
            } else if ("triage".equals(action)) {
                if (!dao.triageRecommendationsEnabled()) throw new IllegalArgumentException("Symptom recommendations are temporarily disabled. Please book an appointment or contact the hospital for assistance.");
                int severity;
                try { severity = Integer.parseInt(request.getParameter("severity")); }
                catch (RuntimeException invalid) { throw new IllegalArgumentException("Severity must be a number from 1 to 10."); }
                String symptoms = cleanClinicalText(request.getParameter("symptoms"));
                String[] selected = request.getParameterValues("selectedSymptoms");
                if (selected != null && selected.length > 0) {
                    Set<String> allowedSymptoms = Set.of("Fever", "Cough", "Skin rash", "Itching", "Tooth pain", "Eye discomfort", "Joint pain", "Stomach discomfort", "Headache", "Breathing difficulty", "Chest pain");
                    for (String symptom : selected) if (!allowedSymptoms.contains(symptom)) throw new IllegalArgumentException("Choose symptoms from the available list.");
                    symptoms = symptoms + "; " + String.join(", ", selected);
                }
                String warningSigns = cleanClinicalText(request.getParameter("warningSigns"));
                String duration = cleanClinicalText(request.getParameter("duration"));
                if (duration.length() > 80) throw new IllegalArgumentException("Duration must be 80 characters or fewer.");
                TriageService.Result result = triageService.assess(symptoms, warningSigns, severity);
                List<String> specialties = "EMERGENCY".equals(result.getUrgency()) ? List.of() : recommendationService.specialties(symptoms, dao.activeSymptomMappings());
                dao.saveTriage(patientId, symptoms, duration, severity, warningSigns, result.getUrgency(), result.getGuidance(), "on".equals(request.getParameter("consent")), specialties);
                request.getSession().setAttribute("lastTriage", result);
                request.getSession().setAttribute("lastTriageSummary", symptoms);
                request.getSession().setAttribute("lastTriageSpecialties", specialties);
                request.getSession().setAttribute("lastTriageDoctors", dao.recommendedDoctors(specialties));
            } else if ("report".equals(action)) {
                Part part = request.getPart("reportFile");
                if (part == null || part.getSize() < 8 || part.getSize() > 10L * 1024 * 1024) throw new IllegalArgumentException("Choose a report smaller than 10 MB.");
                String original = safeOriginalName(submittedFileName(part));
                byte[] header = new byte[8];
                try (var input = part.getInputStream()) { if (input.read(header) < 4) throw new IllegalArgumentException("The selected file is empty or invalid."); }
                String contentType = detectedType(header);
                if (contentType == null) throw new IllegalArgumentException("Only valid PDF, JPG, and PNG files are allowed.");
                Path dir = reportDirectory();
                Files.createDirectories(dir);
                String extension = "application/pdf".equals(contentType) ? ".pdf" : "image/jpeg".equals(contentType) ? ".jpg" : ".png";
                String stored = UUID.randomUUID() + extension;
                Path file = dir.resolve(stored).normalize();
                if (!file.getParent().equals(dir.toAbsolutePath().normalize())) throw new IllegalArgumentException("Invalid report destination.");
                part.write(file.toString());
                try {
                    String summary = reportAnalysis.analyze(file.toFile(), contentType);
                    dao.saveReport(patientId, user.getUserId(), original, stored, contentType, part.getSize(), summary);
                } catch (Exception saveFailure) {
                    Files.deleteIfExists(file);
                    throw saveFailure;
                }
            } else if ("deleteReport".equals(action)) {
                String stored = dao.deleteReportForPatient(Long.parseLong(request.getParameter("reportId")), patientId);
                deleteStoredReportFile(stored);
            } else {
                throw new IllegalArgumentException("Unsupported patient portal action.");
            }
            String result = "deleteReport".equals(action) ? "&deleted=1" : "&success=1";
            response.sendRedirect(request.getContextPath() + "/patient/portal?tab=" + safeTab(request.getParameter("tab")) + result);
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Patient action failed", ex);
            load(request, response, ex instanceof IllegalArgumentException ? ex.getMessage() : "We could not complete that request. Please check your entries and try again.");
        }
    }

    private void notifyAppointment(User user, long appointmentId, String event) {
        try {
            Map<String,Object> details = dao.appointmentEmailDetails(appointmentId);
            if (details != null) EmailNotificationService.appointment(user.getEmail(), user.getFullName(), event,
                    (LocalDateTime) details.get("appointment_time"), String.valueOf(details.get("doctor_name")));
        } catch (Exception mailError) { LOG.log(Level.WARNING, "Appointment saved, but notification email could not be sent", mailError); }
    }

    private void setWaitlistNotice(HttpServletRequest request, LocalDateTime requestedTime, boolean waitlisted) {
        if (waitlisted) {
            String formattedTime = requestedTime.format(DateTimeFormatter.ofPattern("dd MMM yyyy 'at' HH:mm", Locale.ENGLISH));
            request.getSession().setAttribute("appointmentNotice", "The doctor is already booked at " + formattedTime + ". Your booking is in the waiting queue and will be scheduled after the earlier patient is finished.");
        } else {
            request.getSession().setAttribute("appointmentNotice", "Your appointment is booked and pending confirmation.");
        }
    }

    private LocalDateTime parseAppointmentTime(HttpServletRequest request) {
        String date = request.getParameter("appointmentDate");
        String time = request.getParameter("appointmentTime");
        if (date == null || time == null || date.isBlank() || time.isBlank()) {
            throw new IllegalArgumentException("Choose an appointment date and a valid 15-minute slot.");
        }
        try {
            return LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time));
        } catch (java.time.format.DateTimeParseException ex) {
            throw new IllegalArgumentException("Choose a valid date and appointment time.");
        }
    }

    private String cleanClinicalText(String value) {
        return value == null ? "" : value.strip().replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "");
    }

    private void exportPatientData(HttpServletRequest request, HttpServletResponse response) throws IOException {
        User user = (User) request.getSession(false).getAttribute("currentUser");
        if (user == null || user.getRole() != com.shms.model.UserRole.PATIENT) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        String format = request.getParameter("format");
        String dataset = request.getParameter("export");
        if (format == null || !List.of("pdf", "xlsx", "csv").contains(format.toLowerCase(Locale.ROOT))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose PDF, Excel, or CSV.");
            return;
        }
        try {
            long patientId = dao.patientIdByUser(user.getUserId());
            if ("records".equals(dataset) && "pdf".equalsIgnoreCase(format)) {
                response.setContentType("application/pdf");
                response.setHeader("Content-Disposition", "attachment; filename=medical-consultation-reports.pdf");
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("X-Content-Type-Options", "nosniff");
                try { response.getOutputStream().write(MedicalReportPdf.render(dao.recordsForPatient(patientId))); }
                catch (Exception pdfError) { throw new IOException("Unable to generate the medical report PDF.", pdfError); }
                return;
            }
            ExportTable table = switch (dataset == null ? "" : dataset) {
                case "appointments" -> table("My Appointments", "my-appointments",
                        List.of("Date and time", "Doctor", "Specialization", "Reason", "Status"),
                        dao.appointmentsForPatient(user.getUserId()), "appointment_time", "doctor_name", "specialization", "reason", "status");
                case "records" -> table("Medical Records", "my-medical-records",
                        List.of("Date", "Doctor", "Diagnosis", "Treatment notes"),
                        dao.recordsForPatient(patientId), "created_at", "doctor_name", "diagnosis", "treatment_notes");
                case "prescriptions" -> table("Prescriptions", "my-prescriptions",
                        List.of("Date", "Doctor", "Diagnosis", "Prescription"),
                        dao.prescriptionsForPatient(patientId), "created_at", "doctor_name", "diagnosis", "notes");
                case "reports" -> table("My Reports", "my-reports",
                        List.of("Uploaded", "File", "Type", "Size (bytes)", "Analysis notes"),
                        dao.reportsForPatient(patientId), "uploaded_at", "file_name", "content_type", "file_size", "analysis_summary");
                case "triage" -> table("Stored Symptom Assessments", "my-symptom-assessments",
                        List.of("Date", "Symptoms", "Duration", "Severity", "Warning signs", "Urgency", "Guidance"),
                        dao.triageForPatient(patientId), "created_at", "symptoms", "duration", "severity", "warning_signs", "urgency", "guidance");
                default -> null;
            };
            if (table == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose a supported patient record type.");
                return;
            }
            writeExport(response, table, format.toLowerCase(Locale.ROOT));
        } catch (SQLException ex) {
            LOG.log(Level.WARNING, "Patient export failed", ex);
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Your export is temporarily unavailable.");
        }
    }

    private ExportTable table(String title, String fileBase, List<String> headers,
                              List<Map<String, Object>> records, String... fields) {
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, Object> record : records) {
            List<String> row = new ArrayList<>();
            for (String field : fields) row.add(record.get(field) == null ? "" : String.valueOf(record.get(field)));
            rows.add(row);
        }
        return new ExportTable(title, fileBase, headers, rows);
    }

    private void writeExport(HttpServletResponse response, ExportTable table, String format) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        switch (format) {
            case "csv" -> {
                response.setContentType("text/csv;charset=UTF-8");
                response.setHeader("Content-Disposition", "attachment; filename=\"" + table.fileBase + ".csv\"");
                writeCsv(response, table);
            }
            case "xlsx" -> {
                response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                response.setHeader("Content-Disposition", "attachment; filename=\"" + table.fileBase + ".xlsx\"");
                writeXlsx(response, table);
            }
            case "pdf" -> {
                response.setContentType("application/pdf");
                response.setHeader("Content-Disposition", "attachment; filename=\"" + table.fileBase + ".pdf\"");
                writePdf(response, table);
            }
            default -> response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose PDF, Excel, or CSV.");
        }
    }

    private void writeCsv(HttpServletResponse response, ExportTable table) throws IOException {
        PrintWriter out = response.getWriter();
        out.write('\ufeff');
        csvRow(out, table.headers);
        for (List<String> row : table.rows) csvRow(out, row);
        out.flush();
    }

    private void csvRow(PrintWriter out, List<String> values) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) out.write(',');
            String value = values.get(i) == null ? "" : values.get(i);
            if (!value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) value = "'" + value;
            out.write('"');
            out.write(value.replace("\"", "\"\""));
            out.write('"');
        }
        out.write("\r\n");
    }

    private void writeXlsx(HttpServletResponse response, ExportTable table) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream(), StandardCharsets.UTF_8)) {
            zipPart(zip, "[Content_Types].xml", "<?xml version=\"1.0\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");
            zipPart(zip, "_rels/.rels", "<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            String sheetName = table.title.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
            if (sheetName.length() > 31) sheetName = sheetName.substring(0, 31);
            zipPart(zip, "xl/workbook.xml", "<?xml version=\"1.0\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"" + xml(sheetName) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            zipPart(zip, "xl/_rels/workbook.xml.rels", "<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            StringBuilder sheet = new StringBuilder("<?xml version=\"1.0\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
            sheetRow(sheet, 1, table.headers);
            for (int i = 0; i < table.rows.size(); i++) sheetRow(sheet, i + 2, table.rows.get(i));
            sheet.append("</sheetData></worksheet>");
            zip.write(sheet.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    private void zipPart(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private void sheetRow(StringBuilder sheet, int rowNumber, List<String> values) {
        sheet.append("<row r=\"").append(rowNumber).append("\">");
        for (int i = 0; i < values.size(); i++) {
            sheet.append("<c r=\"").append(column(i + 1)).append(rowNumber).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                    .append(xml(values.get(i) == null ? "" : values.get(i))).append("</t></is></c>");
        }
        sheet.append("</row>");
    }

    private String column(int number) {
        StringBuilder name = new StringBuilder();
        while (number > 0) { name.insert(0, (char) ('A' + (number - 1) % 26)); number = (number - 1) / 26; }
        return name.toString();
    }

    private String xml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private void writePdf(HttpServletResponse response, ExportTable table) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            PDPageContentStream stream = new PDPageContentStream(document, page);
            float y = 752;
            y = pdfLine(stream, bold, 15, y, pdfText(table.title));
            y = pdfLine(stream, regular, 9, y - 3, "Exported " + LocalDateTime.now());
            y -= 8;
            for (int index = 0; index < table.rows.size(); index++) {
                y = pdfLine(stream, bold, 10, y, "Record " + (index + 1));
                List<String> row = table.rows.get(index);
                for (int column = 0; column < table.headers.size(); column++) {
                    String value = column < row.size() && row.get(column) != null ? row.get(column) : "";
                    String text = pdfText(table.headers.get(column) + ": " + value);
                    for (int offset = 0; offset < text.length(); offset += 95) {
                        if (y < 42) {
                            stream.close(); page = new PDPage(PDRectangle.LETTER); document.addPage(page);
                            stream = new PDPageContentStream(document, page); y = 752;
                        }
                        y = pdfLine(stream, regular, 9, y, text.substring(offset, Math.min(offset + 95, text.length())));
                    }
                }
                y -= 7;
            }
            stream.close();
            document.save(response.getOutputStream());
        }
    }

    private float pdfLine(PDPageContentStream stream, PDType1Font font, float size, float y, String value) throws IOException {
        stream.beginText(); stream.setFont(font, size); stream.newLineAtOffset(36, y); stream.showText(value); stream.endText();
        return y - 14;
    }

    private String pdfText(String value) {
        StringBuilder text = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) { char ch = value.charAt(i); text.append(ch >= 32 && ch <= 126 ? ch : '?'); }
        return text.toString();
    }

    private record ExportTable(String title, String fileBase, List<String> headers, List<List<String>> rows) {}

    private void load(HttpServletRequest request, HttpServletResponse response, String error) throws ServletException, IOException {
        User user = (User) request.getSession().getAttribute("currentUser");
        try {
            long patientId = dao.patientIdByUser(user.getUserId());
            request.setAttribute("profile", dao.patientByUser(user.getUserId()));
            request.setAttribute("doctors", dao.doctors());
            request.setAttribute("appointments", dao.appointmentsForPatient(user.getUserId()));
            request.setAttribute("admissions", dao.admissionsForPatient(user.getUserId()));
            request.setAttribute("records", dao.recordsForPatient(patientId));
            request.setAttribute("prescriptions", dao.prescriptionsForPatient(patientId));
            request.setAttribute("reports", dao.reportsForPatient(patientId));
            request.setAttribute("triages", dao.triageForPatient(patientId));
            if ("triage".equals(request.getParameter("tab"))) {
                request.setAttribute("lastTriage", request.getSession().getAttribute("lastTriage"));
                request.setAttribute("lastTriageSummary", request.getSession().getAttribute("lastTriageSummary"));
                request.setAttribute("lastTriageSpecialties", request.getSession().getAttribute("lastTriageSpecialties"));
                request.setAttribute("lastTriageDoctors", request.getSession().getAttribute("lastTriageDoctors"));
                request.getSession().removeAttribute("lastTriage");
                request.getSession().removeAttribute("lastTriageSummary");
                request.getSession().removeAttribute("lastTriageSpecialties");
                request.getSession().removeAttribute("lastTriageDoctors");
            }
            request.setAttribute("chatHistory", dao.chatForUser(user.getUserId(), request.getParameter("search")));
            request.setAttribute("error", error);
            request.getRequestDispatcher("/WEB-INF/views/patient/portal.jsp").forward(request, response);
        } catch (SQLException ex) {
            throw new ServletException(ex);
        }
    }

    private Path reportDirectory() {
        String configured = System.getenv("SHMS_REPORT_DIR");
        return Path.of(configured == null || configured.isBlank()
                ? Path.of(System.getProperty("user.home"), "shms-private-reports").toString() : configured).toAbsolutePath().normalize();
    }

    private void deleteStoredReportFile(String storedFileName) {
        if (storedFileName == null || !storedFileName.matches("[0-9a-fA-F-]{36}\\.(pdf|jpg|png)")) return;
        Path dir = reportDirectory();
        Path file = dir.resolve(storedFileName).normalize();
        if (!file.getParent().equals(dir)) return;
        try {
            Files.deleteIfExists(file);
        } catch (IOException ex) {
            LOG.log(Level.WARNING, "Report record was deleted, but its stored file could not be removed", ex);
        }
    }

    private String detectedType(byte[] bytes) {
        if (bytes.length >= 5 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-') return "application/pdf";
        if ((bytes[0] & 255) == 0xff && (bytes[1] & 255) == 0xd8 && (bytes[2] & 255) == 0xff) return "image/jpeg";
        if ((bytes[0] & 255) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G' && (bytes[4] & 255) == 0x0d && (bytes[5] & 255) == 0x0a && (bytes[6] & 255) == 0x1a && (bytes[7] & 255) == 0x0a) return "image/png";
        return null;
    }

    private String safeOriginalName(String submitted) {
        String base = submitted == null ? "report" : Path.of(submitted.replace('\\', '/')).getFileName().toString();
        String safe = base.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        return safe.isBlank() ? "report" : safe.substring(0, Math.min(255, safe.length()));
    }

    private String submittedFileName(Part part) {
        String header = part.getHeader("content-disposition");
        for (String token : header.split(";")) {
            if (token.trim().startsWith("filename")) {
                return token.substring(token.indexOf('=') + 1).trim().replace("\"", "");
            }
        }
        return "report";
    }

    private String safeTab(String tab) {
        return tab == null || tab.isBlank() ? "dashboard" : tab;
    }

    private String patientAwareReply(String message, long userId) throws SQLException {
        String text = message.toLowerCase(java.util.Locale.ROOT);
        if (text.contains("appointment") || text.contains("booking") || text.contains("upcoming")) {
            var appointments = dao.appointmentsForPatient(userId);
            if (appointments.isEmpty()) return "Your account has no appointments recorded. You can request one from Patient Portal > Appointments.";
            StringBuilder reply = new StringBuilder("Your appointment records (latest first): ");
            for (int i = 0; i < Math.min(5, appointments.size()); i++) {
                var row = appointments.get(i);
                if (i > 0) reply.append("; ");
                reply.append(row.get("appointment_time")).append(" with ").append(row.get("doctor_name"))
                        .append(" — ").append(row.get("status"));
            }
            return reply.toString();
        }
        if (text.contains("doctor") || text.contains("department") || text.contains("specialist")) {
            var doctors = dao.doctors();
            if (doctors.isEmpty()) return "There are no active doctors listed in the system right now. Please contact hospital staff for current availability.";
            StringBuilder reply = new StringBuilder("Active doctors currently listed: ");
            for (int i = 0; i < Math.min(8, doctors.size()); i++) {
                var row = doctors.get(i);
                if (i > 0) reply.append("; ");
                reply.append(row.get("full_name")).append(" — ").append(row.get("specialization"));
                if (row.get("department") != null) reply.append(" (" ).append(row.get("department")).append(")");
            }
            reply.append(". The system does not have live schedules; confirm availability with the hospital.");
            return reply.toString();
        }
        return chatbot.reply(message);
    }
}
