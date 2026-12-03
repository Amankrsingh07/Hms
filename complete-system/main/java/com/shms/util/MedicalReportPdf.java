package com.shms.util;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/** Shared, printable clinical consultation report used for downloads and email attachments. */
public final class MedicalReportPdf {
    private static final float LEFT = 46;
    private static final float RIGHT = 549;
    private static final float WIDTH = RIGHT - LEFT;
    private static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private MedicalReportPdf() { }

    public static byte[] render(Map<String,Object> report) throws Exception {
        return render(List.of(report));
    }

    public static byte[] render(List<Map<String,Object>> reports) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Writer writer = new Writer(document);
            Map<String,Object> patient = reports == null || reports.isEmpty() ? Map.of() : reports.get(0);
            writer.header(patient);
            if (reports == null || reports.isEmpty()) {
                writer.section("CONSULTATION RECORDS");
                writer.paragraph("Record", "No consultation records are available in this export.");
            } else {
                for (int i = 0; i < reports.size(); i++) {
                    Map<String,Object> report = reports.get(i);
                    writer.ensure(105);
                    writer.section("CONSULTATION " + (i + 1));
                    writer.paragraph("Report saved", dateTime(report.get("created_at")));
                    String doctor = value(report, "doctor_name");
                    String specialty = value(report, "specialization");
                    writer.paragraph("Consulting clinician", specialty.equals("Not recorded") ? doctor : doctor + "  |  " + specialty);
                    writer.paragraph("Appointment", value(report, "appointment_time"));
                    writer.paragraph("Visit reason", value(report, "appointment_reason"));

                    writer.section("DOCTOR'S ASSESSMENT");
                    writer.paragraph("Assessment / diagnosis", value(report, "diagnosis"));

                    writer.section("VITALS & RELEVANT HISTORY");
                    writer.paragraph("Vitals", "Vitals were not recorded with this consultation.");
                    writer.paragraph("Patient profile", profileSummary(report));

                    writer.section("CLINICAL NOTES & NEXT STEPS");
                    writer.paragraph("Doctor's notes", value(report, "treatment_notes"));

                    writer.section("PRESCRIPTION");
                    writer.paragraph("Prescription notes", value(report, "prescription_notes"));
                    writer.paragraph("Medicines", value(report, "prescription_items"));
                    writer.rule();
                }
            }
            writer.finish();
            document.save(output);
            return output.toByteArray();
        }
    }

    private static String profileSummary(Map<String,Object> report) {
        return "Date of birth: " + value(report, "date_of_birth")
                + "  |  Gender: " + value(report, "gender")
                + "  |  Blood group: " + value(report, "blood_group")
                + "  |  Allergies: not recorded in patient profile";
    }

    private static String value(Map<String,Object> map, String key) { return value(map, key, null); }
    private static String value(Map<String,Object> map, String key, String fallbackKey) {
        Object result = map.get(key);
        if ((result == null || String.valueOf(result).isBlank()) && fallbackKey != null) result = map.get(fallbackKey);
        return result == null || String.valueOf(result).isBlank() ? "Not recorded" : String.valueOf(result);
    }

    private static String dateTime(Object value) {
        if (value == null || String.valueOf(value).isBlank()) return "Not recorded";
        LocalDateTime local = null;
        if (value instanceof java.sql.Timestamp timestamp) local = timestamp.toLocalDateTime();
        else if (value instanceof LocalDateTime dateTime) local = dateTime;
        if (local != null) return local.format(DateTimeFormatter.ofPattern("dd MMM uuuu, hh:mm:ss a"));
        return String.valueOf(value).replace('T', ' ');
    }

    private static String ascii(String text) {
        StringBuilder clean = new StringBuilder();
        for (char ch : text.toCharArray()) clean.append(ch >= 32 && ch <= 126 || ch == '\n' || ch == '\r' ? ch : '?');
        return clean.toString();
    }

    private static final class Writer {
        private final PDDocument document;
        private PDPage page;
        private PDPageContentStream stream;
        private float y;
        private Writer(PDDocument document) throws Exception { this.document = document; newPage(); }

        private void newPage() throws Exception {
            if (stream != null) stream.close();
            page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = 798;
            color(18, 56, 78);
            stream.addRect(LEFT, y - 59, WIDTH, 59); stream.fill();
            text(BOLD, 17, LEFT + 15, y - 25, "CLINICAL CONSULTATION REPORT", 255, 255, 255);
            text(REGULAR, 8, LEFT + 15, y - 43, "SMART HMS  |  CONFIDENTIAL PATIENT DOCUMENT", 218, 237, 242);
            text(BOLD, 7, RIGHT - 82, y - 17, "PRIVATE", 153, 231, 222);
            y -= 76;
        }

        private void header(Map<String,Object> patient) throws Exception {
            section("PATIENT DETAILS");
            ensure(58);
            cardField(LEFT + 12, y, "PATIENT NAME", value(patient, "patient_name"));
            cardField(LEFT + WIDTH / 2 + 10, y, "DATE OF BIRTH", value(patient, "date_of_birth"));
            cardField(LEFT + 12, y - 25, "GENDER", value(patient, "gender"));
            cardField(LEFT + WIDTH / 2 + 10, y - 25, "BLOOD GROUP", value(patient, "blood_group"));
            strokeColor(203, 218, 225); stream.addRect(LEFT, y - 47, WIDTH, 56); stream.stroke();
            y -= 63;
        }

        private void cardField(float x, float top, String label, String value) throws Exception {
            text(BOLD, 7, x, top, label, 76, 102, 117);
            text(REGULAR, 9, x, top - 14, ascii(value), 32, 46, 55);
        }

        private void section(String title) throws Exception {
            ensure(31);
            color(226, 244, 241);
            stream.addRect(LEFT, y - 19, WIDTH, 22); stream.fill();
            text(BOLD, 9, LEFT + 9, y - 13, ascii(title), 13, 104, 105);
            y -= 29;
        }

        private void paragraph(String label, String value) throws Exception {
            String content = ascii(value == null ? "Not recorded" : value).replace('\r', ' ').replace('\t', ' ');
            String heading = ascii(label) + ":";
            ensure(17);
            text(BOLD, 8.5f, LEFT + 4, y, heading, 50, 66, 78);
            y -= 13;
            for (String line : wrap(content, REGULAR, 9, WIDTH - 10)) {
                ensure(13);
                text(REGULAR, 9, LEFT + 4, y, line, 35, 48, 57);
                y -= 12;
            }
            y -= 4;
        }

        private java.util.List<String> wrap(String text, PDType1Font font, float size, float maxWidth) throws Exception {
            java.util.List<String> lines = new java.util.ArrayList<>();
            for (String paragraph : text.split("\\R", -1)) {
                StringBuilder line = new StringBuilder();
                for (String word : paragraph.split("\\s+")) {
                    if (word.isEmpty()) continue;
                    String candidate = line.isEmpty() ? word : line + " " + word;
                    if (!line.isEmpty() && font.getStringWidth(candidate) * size / 1000f > maxWidth) {
                        lines.add(line.toString()); line.setLength(0); line.append(word);
                    } else {
                        line.setLength(0);
                        line.append(candidate);
                    }
                }
                lines.add(line.toString());
            }
            return lines.isEmpty() ? java.util.List.of("") : lines;
        }

        private void rule() throws Exception {
            ensure(14); strokeColor(215, 226, 230); stream.setLineWidth(.6f);
            stream.moveTo(LEFT, y); stream.lineTo(RIGHT, y); stream.stroke(); y -= 13;
        }

        private void ensure(float height) throws Exception { if (y - height < 54) newPage(); }

        private void text(PDType1Font font, float size, float x, float baseline, String value,
                          int red, int green, int blue) throws Exception {
            stream.beginText(); color(red, green, blue); stream.setFont(font, size);
            stream.newLineAtOffset(x, baseline); stream.showText(ascii(value)); stream.endText();
        }

        private void finish() throws Exception {
            float footerY = 32;
            strokeColor(203, 218, 225); stream.moveTo(LEFT, footerY + 13); stream.lineTo(RIGHT, footerY + 13); stream.stroke();
            text(REGULAR, 7, LEFT, footerY, "Generated from Smart HMS. Missing medical details are identified as not recorded.", 91, 108, 118);
            text(BOLD, 7, RIGHT - 48, footerY, "CONFIDENTIAL", 13, 104, 105);
            stream.close(); stream = null;
        }

        private void color(int red, int green, int blue) throws Exception {
            stream.setNonStrokingColor(red / 255f, green / 255f, blue / 255f);
        }

        private void strokeColor(int red, int green, int blue) throws Exception {
            stream.setStrokingColor(red / 255f, green / 255f, blue / 255f);
        }
    }
}
