package com.shms.util;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.logging.Logger;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/** Optional SMTP notifications. Configure SHMS_SMTP_* environment variables to enable. */
public final class EmailNotificationService {
    private static final Logger LOG = Logger.getLogger(EmailNotificationService.class.getName());
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private static final Object TOKEN_LOCK = new Object();
    private static volatile String cachedAccessToken;
    private static volatile long cachedTokenExpiry;
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private EmailNotificationService() { }

    public static boolean configured() {
        if (env("SHMS_SMTP_HOST").isBlank() || env("SHMS_SMTP_FROM").isBlank() || env("SHMS_SMTP_USER").isBlank()) return false;
        if ("app-password".equalsIgnoreCase(env("SHMS_SMTP_AUTH"))) return !env("SHMS_SMTP_PASSWORD").isBlank();
        return !env("SHMS_SMTP_CLIENT_ID").isBlank() && Files.isRegularFile(tokenPath());
    }

    public static void registration(String name, String email, String phone) throws Exception {
        String body = "Thank you for registering with Smart Hospital Management System, " + name + ".\n\n"
                + "Your patient account has been created. You can now sign in using this email address.\n"
                + "For your records, your registration details are attached as a PDF. Your password is never included.\n\n"
                + "Please contact the hospital for urgent medical concerns.";
        send(email, "Thank you for registering with Smart HMS", body, "registration-details.pdf", patientPdf(name, email, phone));
    }

    public static void login(String name, String email) throws Exception {
        send(email, "Smart HMS sign-in notification", "Hello " + name + ",\n\nA sign-in to your Smart HMS patient account was successful. If this was not you, contact the hospital and change your password.", null, null);
    }

    public static void appointment(String email, String name, String event, LocalDateTime time, String doctor) throws Exception {
        send(email, "Smart HMS appointment " + event.toLowerCase(), "Hello " + name + ",\n\n"
                + "Your appointment was " + event + ".\nDoctor: " + doctor + "\nDate and time: " + WHEN.format(time)
                + "\n\nPlease sign in to your patient portal for details or to request a change.", null, null);
    }

    public static void reportSaved(String email, String name, String doctor) throws Exception {
        send(email, "A medical record is available in Smart HMS", "Hello " + name + ",\n\n"
                + doctor + " has saved a consultation record to your patient portal. Sign in to view it securely. This email does not contain medical details.", null, null);
    }

    public static void reportSaved(String email, String name, String doctor, Map<String, Object> details) throws Exception {
        send(email, "Medical report and prescription saved in Smart HMS", "Hello " + name + ",\n\n"
                + doctor + " has saved or updated your medical report and prescription. A PDF copy is attached. "
                + "Please keep it private and contact the hospital if you need help understanding it.",
                "medical-report.pdf", MedicalReportPdf.render(details));
    }

    public static void doctorUnavailable(String email, String name, LocalDateTime time, String doctor) throws Exception {
        send(email, "Action needed: your Smart HMS appointment", "Hello " + name + ",\n\n"
                + "Dr. " + doctor + " is unavailable for your appointment on " + WHEN.format(time) + ". "
                + "Please sign in to your patient portal and use Reschedule, or contact the hospital for help. We apologize for the inconvenience.", null, null);
    }

    public static void reminder(String email, String name, LocalDateTime time, String doctor) throws Exception {
        send(email, "Reminder: Smart HMS appointment", "Hello " + name + ",\n\n"
                + "This is a reminder for your appointment with " + doctor + " on " + WHEN.format(time) + ".", null, null);
    }

    public static void doctorAttendance(String email, String name, String action, Map<String,Object> details) throws Exception {
        boolean checkIn = "checkIn".equals(action);
        String event = checkIn ? "Check-in" : "Check-out";
        StringBuilder body = new StringBuilder("Hello Dr. ").append(name).append(",\n\n")
                .append("Your hospital attendance ").append(checkIn ? "check-in" : "check-out")
                .append(" was recorded successfully.\n")
                .append("Attendance date: ").append(details.get("attendance_date")).append("\n");
        appendAttendanceLocation(body, event, details.get(checkIn ? "check_in" : "check_out"),
                details.get(checkIn ? "check_in_latitude" : "check_out_latitude"),
                details.get(checkIn ? "check_in_longitude" : "check_out_longitude"),
                details.get(checkIn ? "check_in_accuracy_m" : "check_out_accuracy_m"));
        if (!checkIn) {
            appendAttendanceLocation(body, "Check-in", details.get("check_in"), details.get("check_in_latitude"),
                    details.get("check_in_longitude"), details.get("check_in_accuracy_m"));
        }
        body.append("\nThis message confirms the attendance entry saved by Smart HMS.");
        send(email, "Smart HMS doctor attendance " + (checkIn ? "check-in" : "check-out"), body.toString(), null, null);
    }

    private static void appendAttendanceLocation(StringBuilder body, String label, Object time, Object latitude, Object longitude, Object accuracy) {
        body.append(label).append(" time: ").append(time == null ? "Not recorded" : time).append("\n")
                .append(label).append(" location: ");
        if (latitude instanceof Number && longitude instanceof Number) {
            double lat = ((Number) latitude).doubleValue();
            double lon = ((Number) longitude).doubleValue();
            body.append(lat).append(", ").append(lon).append("\n")
                    .append("Map: https://maps.google.com/?q=").append(lat).append(",").append(lon).append("\n");
        } else body.append("Not available\n");
        body.append("GPS accuracy: ").append(accuracy == null ? "Not available" : accuracy + " m").append("\n");
    }

    private static void send(String to, String subject, String body, String attachmentName, byte[] attachment) throws Exception {
        if (!configured()) return;
        Properties props = new Properties();
        props.put("mail.smtp.host", env("SHMS_SMTP_HOST"));
        props.put("mail.smtp.port", envOr("SHMS_SMTP_PORT", "587"));
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", envOr("SHMS_SMTP_STARTTLS", "true"));
        boolean oauth2 = !"app-password".equalsIgnoreCase(env("SHMS_SMTP_AUTH"));
        if (oauth2) {
            props.put("mail.smtp.auth.mechanisms", "XOAUTH2");
            props.put("mail.smtp.sasl.enable", "true");
            props.put("mail.smtp.sasl.mechanisms", "XOAUTH2");
            props.put("mail.smtp.auth.login.disable", "true");
            props.put("mail.smtp.auth.plain.disable", "true");
        }
        props.put("mail.smtp.connectiontimeout", "10000"); props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        Session session = Session.getInstance(props, new Authenticator() {
            @Override protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(env("SHMS_SMTP_USER"), oauth2 ? accessToken() : env("SHMS_SMTP_PASSWORD"));
            }
        });
        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(env("SHMS_SMTP_FROM")));
        message.setRecipient(Message.RecipientType.TO, new InternetAddress(to));
        message.setSubject(subject, "UTF-8");
        if (attachment == null) message.setText(body, "UTF-8");
        else {
            MimeBodyPart text = new MimeBodyPart(); text.setText(body, "UTF-8");
            MimeBodyPart file = new MimeBodyPart(); file.setContent(attachment, "application/pdf"); file.setFileName(attachmentName);
            MimeMultipart parts = new MimeMultipart(); parts.addBodyPart(text); parts.addBodyPart(file); message.setContent(parts);
        }
        Transport.send(message);
        LOG.info("SMTP accepted a patient notification message.");
    }

    private static String accessToken() {
        long now = System.currentTimeMillis();
        if (cachedAccessToken != null && cachedTokenExpiry - now > 60_000) return cachedAccessToken;
        synchronized (TOKEN_LOCK) {
            now = System.currentTimeMillis();
            if (cachedAccessToken != null && cachedTokenExpiry - now > 60_000) return cachedAccessToken;
            String clientId = env("SHMS_SMTP_CLIENT_ID");
            String refreshToken;
            try { refreshToken = Files.readString(tokenPath(), StandardCharsets.UTF_8).trim(); }
            catch (Exception e) { throw new IllegalStateException("Outlook OAuth token cache is unavailable.", e); }
            String form = "client_id=" + form(clientId)
                    + "&grant_type=refresh_token&refresh_token=" + form(refreshToken)
                    + "&scope=" + form("https://outlook.office.com/SMTP.Send offline_access");
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create("https://login.microsoftonline.com/consumers/oauth2/v2.0/token"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form)).build();
                HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) throw new IllegalStateException("Outlook OAuth token refresh failed (HTTP " + response.statusCode() + "). Reauthorize the sender account.");
                String token = jsonValue(response.body(), "access_token");
                long lifetime = Long.parseLong(jsonValue(response.body(), "expires_in"));
                String rotatedRefreshToken = jsonValue(response.body(), "refresh_token");
                cachedAccessToken = token;
                cachedTokenExpiry = System.currentTimeMillis() + lifetime * 1000;
                if (rotatedRefreshToken != null && !rotatedRefreshToken.isBlank()) {
                    Path cache = tokenPath();
                    Path temp = cache.resolveSibling(cache.getFileName() + ".tmp");
                    Files.createDirectories(cache.getParent());
                    Files.writeString(temp, rotatedRefreshToken, StandardCharsets.UTF_8);
                    Files.move(temp, cache, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                }
                return token;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Outlook OAuth token refresh was interrupted.", e);
            } catch (Exception e) {
                if (e instanceof IllegalStateException) throw (IllegalStateException)e;
                throw new IllegalStateException("Unable to refresh the Outlook OAuth token.", e);
            }
        }
    }

    private static String form(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static Path tokenPath() {
        String configured = env("SHMS_SMTP_REFRESH_TOKEN_FILE");
        return Path.of(configured.isBlank() ? "target/hospital-oauth/refresh-token.txt" : configured);
    }
    private static String jsonValue(String json, String key) {
        Matcher matcher = Pattern.compile("\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*(?:\\\"((?:\\\\.|[^\\\"])*)\\\"|([0-9]+))").matcher(json);
        if (!matcher.find()) throw new IllegalStateException("Outlook OAuth response omitted " + key + ".");
        return matcher.group(1) != null ? matcher.group(1).replace("\\\\/", "/").replace("\\\\\"", "\"").replace("\\\\\\\\", "\\\\") : matcher.group(2);
    }

    private static byte[] patientPdf(String name, String email, String phone) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(); document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                line(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 18, 740, "Smart HMS - Patient Registration");
                line(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12, 700, "Name: " + safe(name));
                line(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12, 678, "Email: " + safe(email));
                line(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12, 656, "Phone: " + safe(phone));
                line(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10, 610, "Generated: " + WHEN.format(LocalDateTime.now()));
                line(stream, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10, 580, "Keep this document for your records. Passwords and medical information are not included.");
            }
            document.save(output); return output.toByteArray();
        }
    }

    private static byte[] medicalPdf(Map<String, Object> details) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            int[] y = {740};
            PDPage[] page = {new PDPage()}; document.addPage(page[0]);
            PDPageContentStream[] stream = {new PDPageContentStream(document, page[0])};
            try {
                writePdfField(document, page, stream, y, bold, regular, "Smart HMS - Medical Report and Prescription");
                writePdfField(document, page, stream, y, bold, regular, "Patient: " + value(details, "patient_name"));
                writePdfField(document, page, stream, y, bold, regular, "Doctor: " + value(details, "doctor_name"));
                writePdfField(document, page, stream, y, bold, regular, "Appointment: " + value(details, "appointment_time"));
                writePdfField(document, page, stream, y, bold, regular, "Diagnosis / assessment: " + value(details, "diagnosis"));
                writePdfField(document, page, stream, y, bold, regular, "Care notes: " + value(details, "treatment_notes"));
                writePdfField(document, page, stream, y, bold, regular, "Prescription notes: " + value(details, "prescription_notes"));
                writePdfField(document, page, stream, y, bold, regular, "Medicines: " + value(details, "prescription_items"));
                writePdfField(document, page, stream, y, regular, regular,
                        "This document contains confidential health information. Share it only with your care team.");
            } finally { stream[0].close(); }
            document.save(output); return output.toByteArray();
        }
    }

    private static void writePdfField(PDDocument document, PDPage[] page, PDPageContentStream[] stream, int[] y,
                                      PDType1Font labelFont, PDType1Font bodyFont, String content) throws Exception {
        String text = safe(content == null ? "Not provided" : content);
        int offset = 0;
        while (offset < text.length() || (text.isEmpty() && offset == 0)) {
            if (y[0] < 60) {
                stream[0].close(); page[0] = new PDPage(); document.addPage(page[0]);
                stream[0] = new PDPageContentStream(document, page[0]); y[0] = 740;
            }
            int end = Math.min(text.length(), offset + 95);
            if (end < text.length()) { int split = text.lastIndexOf(' ', end); if (split > offset) end = split; }
            String part = text.substring(offset, end).strip();
            PDType1Font font = offset == 0 ? labelFont : bodyFont;
            line(stream[0], font, 11, y[0], part);
            y[0] -= 18; offset = end;
            while (offset < text.length() && text.charAt(offset) == ' ') offset++;
            if (text.isEmpty()) offset++;
        }
    }

    private static String value(Map<String, Object> details, String key) {
        Object value = details.get(key);
        return value == null || String.valueOf(value).isBlank() ? "Not provided" : String.valueOf(value);
    }
    private static void line(PDPageContentStream s, PDType1Font font, int size, int y, String value) throws Exception {
        s.beginText(); s.setFont(font, size); s.newLineAtOffset(48, y); s.showText(safe(value)); s.endText();
    }
    private static String safe(String value) {
        if (value == null) return "Not provided";
        StringBuilder out = new StringBuilder(); for (char c : value.toCharArray()) out.append(c >= 32 && c <= 126 ? c : ' ');
        return out.toString();
    }
    private static String env(String key) { String v = System.getenv(key); return v == null ? "" : v.trim(); }
    private static String envOr(String key, String fallback) { String v = env(key); return v.isBlank() ? fallback : v; }
}
