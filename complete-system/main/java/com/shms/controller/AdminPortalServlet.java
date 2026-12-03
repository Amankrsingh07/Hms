package com.shms.controller;

import com.shms.dao.AppDao;
import com.shms.model.User;
import com.shms.model.UserRole;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet(urlPatterns = {"/admin/portal", "/appointments/export"})
public class AdminPortalServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(AdminPortalServlet.class.getName());
    private final AppDao dao = new AppDao();
    private static final List<String> HEADERS = List.of("Patient ID", "Name", "Email", "Phone", "Status", "Date of Birth", "Gender", "Blood Group", "Address", "Emergency Contact");

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        if ("/appointments/export".equals(request.getServletPath())) {
            exportAppointments(request, response);
            return;
        }
        if (request.getParameter("attendanceExport") != null) {
            exportAttendance(request, response);
            return;
        }
        User current = request.getSession(false) == null ? null : (User) request.getSession(false).getAttribute("currentUser");
        if (current == null || current.getRole() != UserRole.ADMIN || !"ACTIVE".equals(current.getStatus())) { response.sendError(HttpServletResponse.SC_FORBIDDEN); return; }
        try { if (!dao.isActiveAdmin(current.getUserId())) { request.getSession(false).invalidate(); response.sendError(HttpServletResponse.SC_FORBIDDEN); return; } }
        catch (SQLException ex) { response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE); return; }
        if ("beds".equals(request.getParameter("ajax"))) {
            writeBedSnapshot(response);
            return;
        }
        if (request.getParameter("export") != null) {
            exportPatients(request, response);
            return;
        }
        load(request, response, null);
    }

    private void writeBedSnapshot(HttpServletResponse response) throws IOException {
        try {
            response.setContentType("application/json;charset=UTF-8");
            response.setHeader("Cache-Control", "no-store");
            var beds = dao.beds();
            var out = response.getWriter();
            out.write("[");
            for (int i = 0; i < beds.size(); i++) {
                var bed = beds.get(i);
                if (i > 0) out.write(",");
                out.write("{\"id\":" + bed.get("bed_id")
                        + ",\"status\":\"" + json(String.valueOf(bed.get("status")))
                        + "\",\"patient\":\"" + json(String.valueOf(bed.get("patient_name") == null ? "" : bed.get("patient_name")))
                        + "\",\"updated\":\"" + json(String.valueOf(bed.get("last_updated"))) + "\"}");
            }
            out.write("]");
        } catch (SQLException ex) {
            LOG.log(Level.WARNING, "Bed snapshot failed", ex);
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Bed status is temporarily unavailable.");
        }
    }

    private String json(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "\\r").replace("\n", "\\n");
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        User user = (User) request.getSession().getAttribute("currentUser");
        if (user == null || user.getRole() != UserRole.ADMIN || !"ACTIVE".equals(user.getStatus())) { response.sendError(HttpServletResponse.SC_FORBIDDEN); return; }
        try { if (!dao.isActiveAdmin(user.getUserId())) { request.getSession(false).invalidate(); response.sendError(HttpServletResponse.SC_FORBIDDEN); return; } }
        catch (SQLException ex) { response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE); return; }
        String action = request.getParameter("action");
        try {
            if ("department".equals(action)) {
                dao.addDepartment(request.getParameter("name"), request.getParameter("description"));
            } else if ("createPatient".equals(action)) {
                dao.createPatient(request.getParameter("fullName"), request.getParameter("email"), request.getParameter("phone"), request.getParameter("password"), request.getParameter("bloodGroup"), request.getParameter("address"));
            } else if ("updatePatient".equals(action)) {
                dao.updatePatient(parseLong(request.getParameter("patientId")), request.getParameter("fullName"), request.getParameter("email"), request.getParameter("phone"), request.getParameter("bloodGroup"), request.getParameter("dateOfBirth"), request.getParameter("gender"), request.getParameter("address"), request.getParameter("emergencyContact"));
            } else if ("deletePatient".equals(action)) {
                dao.deactivatePatient(parseLong(request.getParameter("patientId")));
            } else if ("createDoctor".equals(action)) {
                String departmentSelection = request.getParameter("departmentId");
                boolean otherDepartment = "other".equals(departmentSelection);
                if (otherDepartment && (request.getParameter("newDepartmentName") == null || request.getParameter("newDepartmentName").isBlank())) throw new IllegalArgumentException("Enter a department name.");
                dao.createDoctor(request.getParameter("fullName"), request.getParameter("email"), request.getParameter("phone"), request.getParameter("password"), otherDepartment ? 0 : parseLong(departmentSelection), otherDepartment ? request.getParameter("newDepartmentName") : null, request.getParameter("specialization"), request.getParameter("qualification"), request.getParameter("availability"));
            } else if ("updateDoctorPhone".equals(action)) {
                dao.updateDoctorPhone(parseLong(request.getParameter("userId")), request.getParameter("phone"));
            } else if ("approveDoctor".equals(action)) {
                dao.approveDoctorAccount(parseLong(request.getParameter("userId")));
            } else if ("deactivateDoctor".equals(action)) {
                dao.deactivateDoctor(parseLong(request.getParameter("userId")));
            } else if ("deleteDoctor".equals(action)) {
                dao.deleteInactiveDoctor(parseLong(request.getParameter("userId")));
            } else if ("createAdmin".equals(action)) {
                dao.createAdminAccount(request.getParameter("fullName"), request.getParameter("email"), request.getParameter("phone"), request.getParameter("password"));
            } else if ("createNursingStaff".equals(action)) {
                String nursingDepartment = request.getParameter("departmentId");
                dao.createNursingStaff(request.getParameter("fullName"),request.getParameter("email"),request.getParameter("phone"),request.getParameter("password"),request.getParameter("staffType"),request.getParameter("designation"),"other".equals(nursingDepartment) ? 0 : parseLong(nursingDepartment),request.getParameter("newDepartmentName"),request.getParameter("shift"));
            } else if ("approveNursingStaff".equals(action)) {
                dao.approveNursingStaff(parseLong(request.getParameter("userId")));
            } else if ("deactivateNursingStaff".equals(action)) {
                dao.deactivateNursingStaff(parseLong(request.getParameter("userId")));
            } else if ("deleteNursingStaff".equals(action)) {
                dao.deleteInactiveNursingStaff(parseLong(request.getParameter("userId")));
            } else if ("updateNursingStaff".equals(action)) {
                dao.updateNursingStaffAdmin(parseLong(request.getParameter("userId")),request.getParameter("staffType"),request.getParameter("designation"),parseLong(request.getParameter("departmentId")),request.getParameter("shift"),request.getParameter("availability"));
            } else if ("assignNursingAdmission".equals(action)) {
                dao.assignNursingAdmission(parseLong(request.getParameter("admissionId")), parseLong(request.getParameter("userId")), user.getUserId());
            } else if ("unassignNursingAdmission".equals(action)) {
                dao.removeNursingAssignment(parseLong(request.getParameter("admissionId")));
            } else if ("setAttendanceStatus".equals(action)) {
                dao.setNursingAttendanceStatus(parseLong(request.getParameter("userId")),java.time.LocalDate.parse(request.getParameter("attendanceDate")),request.getParameter("attendanceStatus"));
                request.getSession().setAttribute("adminNotice", "Attendance status saved.");
            } else if ("setAttendanceGeofence".equals(action)) {
                dao.saveAttendanceGeofence(request.getParameter("latitude"), request.getParameter("longitude"), request.getParameter("radiusMeters"));
                request.getSession().setAttribute("adminNotice", "Hospital attendance area saved. Check-in and check-out are now restricted to this area.");
            } else if ("editAttendance".equals(action)) {
                dao.editNursingAttendance(parseLong(request.getParameter("userId")),java.time.LocalDate.parse(request.getParameter("attendanceDate")),request.getParameter("attendanceStatus"),request.getParameter("checkIn"),request.getParameter("checkOut"));
                request.getSession().setAttribute("adminNotice", "Attendance record updated.");
            } else if ("deleteAttendance".equals(action)) {
                dao.deleteNursingAttendance(parseLong(request.getParameter("userId")),java.time.LocalDate.parse(request.getParameter("attendanceDate")));
                request.getSession().setAttribute("adminNotice", "Attendance record deleted.");
            } else if ("departmentStatus".equals(action)) {
                dao.setDepartmentActive(Long.parseLong(request.getParameter("departmentId")), Boolean.parseBoolean(request.getParameter("active")));
            } else if ("appointmentStatus".equals(action)) {
                long appointmentId = Long.parseLong(request.getParameter("appointmentId"));
                String nextStatus = request.getParameter("status");
                var appointment = "CANCELLED".equalsIgnoreCase(nextStatus) ? dao.appointmentEmailDetails(appointmentId) : null;
                dao.updateAppointmentStatus(appointmentId, nextStatus);
                if (appointment != null && !"CANCELLED".equalsIgnoreCase(String.valueOf(appointment.get("appointment_status"))))
                    sendCancellationNotice(appointment, "cancelled by the hospital");
            } else if ("triageStatus".equals(action)) {
                dao.updateTriageStatus(parseLong(request.getParameter("assessmentId")), request.getParameter("status"), user.getUserId());
            } else if ("toggleSymptomRecommendations".equals(action)) {
                dao.setTriageRecommendationsEnabled("true".equals(request.getParameter("enabled")), user.getUserId());
            } else if ("addSymptomMapping".equals(action)) {
                dao.saveSymptomMapping(request.getParameter("symptomKeyword"), request.getParameter("specialty"), user.getUserId());
            } else if ("symptomMappingStatus".equals(action)) {
                dao.setSymptomMappingActive(parseLong(request.getParameter("mappingId")), "true".equals(request.getParameter("active")), user.getUserId());
            } else if ("reviewCancellation".equals(action)) {
                long requestId=parseLong(request.getParameter("requestId")); boolean approved="APPROVE".equals(request.getParameter("decision"));
                var cancellation = approved ? dao.cancellationEmailDetails(requestId) : null;
                dao.reviewCancellationRequest(user.getUserId(),requestId,approved,request.getParameter("decisionReason"));
                if (approved && cancellation != null) sendCancellationNotice(cancellation, "cancelled by the hospital after your request");
            } else if ("deleteAppointment".equals(action)) {
                long appointmentId = Long.parseLong(request.getParameter("appointmentId"));
                var appointment = dao.appointmentEmailDetails(appointmentId);
                dao.deleteAppointment(appointmentId);
                sendCancellationNotice(appointment, "cancelled by the hospital");
            } else if ("bed".equals(action)) {
                dao.addBed(request.getParameter("bedNumber"), request.getParameter("ward"), parseLong(request.getParameter("departmentId")), request.getParameter("bedType"), request.getParameter("status"));
            } else if ("bedStatus".equals(action)) {
                dao.changeBedStatus(Long.parseLong(request.getParameter("bedId")), request.getParameter("status"), user.getUserId(), request.getParameter("reason"));
            } else if ("allocateBed".equals(action)) {
                dao.allocateBed(Long.parseLong(request.getParameter("bedId")), Long.parseLong(request.getParameter("patientId")), user.getUserId());
            } else if ("discharge".equals(action)) {
                dao.discharge(Long.parseLong(request.getParameter("admissionId")), user.getUserId());
            } else {
                throw new IllegalArgumentException("Unsupported admin portal action.");
            }
            response.sendRedirect(adminActionRedirect(request, action));
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Admin action failed", ex);
            load(request, response, ex instanceof IllegalArgumentException ? ex.getMessage() : "We could not complete that request. Please check your entries and try again.");
        }
    }

    private void sendCancellationNotice(Map<String, Object> appointment, String event) {
        if (appointment == null) return;
        try { com.shms.util.EmailNotificationService.appointment(String.valueOf(appointment.get("patient_email")),
                String.valueOf(appointment.get("patient_name")), event,
                (java.time.LocalDateTime) appointment.get("appointment_time"), String.valueOf(appointment.get("doctor_name"))); }
        catch (Exception mailError) { LOG.log(Level.WARNING, "Appointment cancellation saved, but patient email could not be sent", mailError); }
    }

    private void load(HttpServletRequest request, HttpServletResponse response, String error) throws ServletException, IOException {
        try {
            User current = (User) request.getSession(false).getAttribute("currentUser");
            if (current == null || current.getRole() != UserRole.ADMIN || !"ACTIVE".equals(current.getStatus())) { response.sendError(HttpServletResponse.SC_FORBIDDEN); return; }
            request.setAttribute("stats", dao.adminStats());
            request.setAttribute("departments", dao.departments());
            request.setAttribute("doctors", dao.doctors());
            request.setAttribute("pendingDoctorApplications", dao.pendingDoctorApplications());
            request.setAttribute("adminAccounts", dao.adminAccounts());
            request.setAttribute("patients", dao.patients());
            request.setAttribute("appointments", dao.appointments());
            if ("ai-manager".equals(request.getParameter("tab"))) {
                request.setAttribute("triageStats", dao.triageStats());
                request.setAttribute("triageAssessments", dao.adminTriageAssessments(request.getParameter("search"), request.getParameter("status"), request.getParameter("from"), request.getParameter("to"), request.getParameter("department")));
                request.setAttribute("triageDepartments", dao.departments());
                request.setAttribute("triageEnabled", dao.triageRecommendationsEnabled());
                request.setAttribute("symptomMappings", dao.symptomMappings());
            }
            request.setAttribute("cancellationRequests", dao.pendingCancellationRequests());
            request.setAttribute("beds", dao.beds());
            request.setAttribute("admissions", dao.activeAdmissions());
            request.setAttribute("nursingStaff",dao.nursingStaff());
            request.setAttribute("attendanceGeofence",dao.attendanceGeofence());
            request.setAttribute("attendanceStaff",dao.attendanceStaff());
            request.setAttribute("nursingAssignments",dao.nursingAssignments());
            String from=request.getParameter("from"), to=request.getParameter("to");
            String requestedReportMode=request.getParameter("reportMode");
            String reportMode=requestedReportMode!=null&&java.util.Set.of("RANGE","MONTH").contains(requestedReportMode)?requestedReportMode:"DAY";
            java.time.LocalDate today=java.time.LocalDate.now();
            java.time.LocalDate fromDate=today.minusDays(29),toDate=today;
            try {
                if("DAY".equals(reportMode)) {
                    String day=request.getParameter("day");
                    fromDate=day==null||day.isBlank()?today:java.time.LocalDate.parse(day);
                    toDate=fromDate;
                } else if("MONTH".equals(reportMode)) {
                    String month=request.getParameter("month");
                    java.time.YearMonth selected=month==null||month.isBlank()?java.time.YearMonth.from(today):java.time.YearMonth.parse(month);
                    fromDate=selected.atDay(1);toDate=selected.atEndOfMonth();
                } else {
                    if(from!=null&&!from.isBlank())fromDate=java.time.LocalDate.parse(from);
                    if(to!=null&&!to.isBlank())toDate=java.time.LocalDate.parse(to);
                }
            }
            catch(java.time.format.DateTimeParseException ex){error="Choose valid report dates.";}
            if(fromDate.isAfter(toDate)||fromDate.isBefore(toDate.minusDays(365))){fromDate=today.minusDays(29);toDate=today;reportMode="RANGE";error="Choose a valid report range of up to 366 days.";}
            request.setAttribute("attendanceFrom",fromDate.toString());request.setAttribute("attendanceTo",toDate.toString());
            String requestedDay=request.getParameter("day");
            request.setAttribute("attendanceDay",requestedDay==null||requestedDay.isBlank()?today.toString():fromDate.toString());
            request.setAttribute("attendanceReportMode",reportMode);
            request.setAttribute("attendanceRole",request.getParameter("role"));request.setAttribute("attendanceStatus",request.getParameter("reportStatus") == null ? request.getParameter("attendanceStatus") : request.getParameter("reportStatus"));request.setAttribute("attendanceUserId",request.getParameter("staffUserId"));
            Long staffUserId=null;
            try { if(request.getParameter("staffUserId")!=null&&!request.getParameter("staffUserId").isBlank())staffUserId=parseLong(request.getParameter("staffUserId")); }
            catch(IllegalArgumentException ex){error="Choose a valid staff member filter.";}
            String requestedRole=request.getParameter("role"),requestedAttendanceStatus=request.getParameter("reportStatus")==null?request.getParameter("attendanceStatus"):request.getParameter("reportStatus");
            String role=requestedRole!=null&&java.util.Set.of("DOCTOR","NURSE","PARAMEDICAL").contains(requestedRole)?requestedRole:null;
            String attendanceStatus=requestedAttendanceStatus!=null&&java.util.Set.of("PRESENT","ABSENT","HALF_DAY","LEAVE").contains(requestedAttendanceStatus)?requestedAttendanceStatus:null;
            request.setAttribute("attendanceReport",dao.nursingAttendanceReport(fromDate,toDate,staffUserId,role,attendanceStatus));
            List<Map<String,Object>> rows=dao.nursingAttendanceReport(fromDate,toDate,staffUserId,role,null);
            Map<Long,Map<String,Object>> monthly=new java.util.LinkedHashMap<>();
            for(Map<String,Object> row:rows){long id=((Number)row.get("user_id")).longValue();Map<String,Object> item=monthly.computeIfAbsent(id,k->{Map<String,Object> m=new java.util.LinkedHashMap<>();m.put("user_id",k);m.put("full_name",row.get("full_name"));m.put("staff_type",row.get("staff_type"));m.put("department",row.get("department"));m.put("present",0);m.put("absent",0);m.put("half_day",0);m.put("leave",0);return m;});String st=String.valueOf(row.get("status")).toLowerCase();String key="HALF_DAY".equals(row.get("status"))?"half_day":st;item.put(key,((Integer)item.get(key))+1);}
            request.setAttribute("attendanceMonthlySummary",new java.util.ArrayList<>(monthly.values()));
            request.setAttribute("attendanceMonth",java.time.YearMonth.from(fromDate).toString());
            request.setAttribute("error", error);
            request.getRequestDispatcher("/WEB-INF/views/admin/portal.jsp").forward(request, response);
        } catch (SQLException ex) {
            throw new ServletException(ex);
        }
    }

    private void exportAttendance(HttpServletRequest request,HttpServletResponse response) throws IOException {
        User user=(User)request.getSession(false).getAttribute("currentUser");
        if(user==null||user.getRole()!=UserRole.ADMIN||!"ACTIVE".equals(user.getStatus())){response.sendError(403);return;}
        try {
            if(!dao.isActiveAdmin(user.getUserId())){request.getSession(false).invalidate();response.sendError(403);return;}
            boolean rangeExport=request.getParameter("from")!=null&&!request.getParameter("from").isBlank()
                    &&request.getParameter("to")!=null&&!request.getParameter("to").isBlank();
            java.time.LocalDate from=rangeExport?java.time.LocalDate.parse(request.getParameter("from")):null;
            java.time.LocalDate to=rangeExport?java.time.LocalDate.parse(request.getParameter("to")):null;
            java.time.YearMonth month=rangeExport?null:java.time.YearMonth.parse(request.getParameter("month"));
            if(rangeExport&&(from.isAfter(to)||from.isBefore(to.minusDays(365)))){response.sendError(400,"Choose a valid report range of up to 366 days.");return;}
            Long staff=request.getParameter("staffUserId")==null||request.getParameter("staffUserId").isBlank()?null:parseLong(request.getParameter("staffUserId"));
            String requestedRole=request.getParameter("role");
            String role=requestedRole!=null&&java.util.Set.of("DOCTOR","NURSE","PARAMEDICAL").contains(requestedRole)?requestedRole:null;
            String requestedStatus=request.getParameter("reportStatus");
            String selectedStatus=requestedStatus!=null&&java.util.Set.of("PRESENT","ABSENT","HALF_DAY","LEAVE").contains(requestedStatus)?requestedStatus:null;
            List<Map<String,Object>> rows=dao.nursingAttendanceReport(rangeExport?from:month.atDay(1),rangeExport?to:month.atEndOfMonth(),staff,role,rangeExport?selectedStatus:null);
            if(rangeExport){
                List<String> detailHeaders=List.of("Date","Staff","Role","Department","Shift","Check in","Check out","Hours worked","Status");
                List<Map<String,Object>> detail=new java.util.ArrayList<>();
                for(Map<String,Object> r:rows){Map<String,Object> m=new java.util.LinkedHashMap<>();m.put("date",r.get("attendance_date"));m.put("full_name",r.get("full_name"));m.put("staff_type",r.get("staff_type"));m.put("department",r.get("department"));m.put("shift_name",r.get("shift_name"));m.put("check_in",r.get("check_in"));m.put("check_out",r.get("check_out"));m.put("hours_worked",r.get("hours_worked"));m.put("status",r.get("status"));detail.add(m);}
                String period=from+"-to-"+to;String type=request.getParameter("attendanceExport");response.setHeader("Cache-Control","no-store");
                if("csv".equals(type)){response.setContentType("text/csv;charset=UTF-8");response.setHeader("Content-Disposition","attachment; filename=attendance-"+period+".csv");PrintWriter out=response.getWriter();out.write('\ufeff');csvRow(out,detailHeaders);for(var m:detail)csvRow(out,attendanceDetailValues(m));}
                else if("xlsx".equals(type)){response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");response.setHeader("Content-Disposition","attachment; filename=attendance-"+period+".xlsx");xlsxRows(response,detailHeaders,detail);}
                else if("pdf".equals(type)){response.setContentType("application/pdf");response.setHeader("Content-Disposition","attachment; filename=attendance-"+period+".pdf");pdfDetailRows(response,detailHeaders,detail,from+" to "+to);}
                else response.sendError(400,"Choose xlsx, csv, or pdf.");
                return;
            }
            Map<Long,Map<String,Object>> summary=new java.util.LinkedHashMap<>();
            for(Map<String,Object> row:rows){long id=((Number)row.get("user_id")).longValue();Map<String,Object> m=summary.computeIfAbsent(id,k->{Map<String,Object>x=new java.util.LinkedHashMap<>();x.put("full_name",row.get("full_name"));x.put("staff_type",row.get("staff_type"));x.put("department",row.get("department"));x.put("present",0);x.put("absent",0);x.put("half_day",0);x.put("leave",0);return x;});String s=String.valueOf(row.get("status"));String k="HALF_DAY".equals(s)?"half_day":s.toLowerCase();m.put(k,((Integer)m.get(k))+1);}
            List<Map<String,Object>> data=new java.util.ArrayList<>(summary.values());List<String> headers=List.of("Staff","Role","Department","Present days","Absent days","Half days","Leave days");
            response.setHeader("Cache-Control","no-store");String type=request.getParameter("attendanceExport");
            if("csv".equals(type)){response.setContentType("text/csv;charset=UTF-8");response.setHeader("Content-Disposition","attachment; filename=monthly-attendance-"+month+".csv");PrintWriter out=response.getWriter();out.write('\ufeff');csvRow(out,headers);for(var m:data)csvRow(out,attendanceValues(m));}
            else if("xlsx".equals(type)){response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");response.setHeader("Content-Disposition","attachment; filename=monthly-attendance-"+month+".xlsx");xlsxRows(response,headers,data);}
            else if("pdf".equals(type)){response.setContentType("application/pdf");response.setHeader("Content-Disposition","attachment; filename=monthly-attendance-"+month+".pdf");pdfRows(response,headers,data,month.toString());}
            else response.sendError(400,"Choose xlsx, csv, or pdf.");
        } catch(SQLException|java.time.DateTimeException ex){response.sendError(400,"Choose a valid month and filters.");}
    }
    private List<String> attendanceValues(Map<String,Object> m){return List.of(val(m,"full_name"),val(m,"staff_type"),val(m,"department"),val(m,"present"),val(m,"absent"),val(m,"half_day"),val(m,"leave"));}
    private List<String> attendanceDetailValues(Map<String,Object> m){return List.of(val(m,"date"),val(m,"full_name"),val(m,"staff_type"),val(m,"department"),val(m,"shift_name"),val(m,"check_in"),val(m,"check_out"),val(m,"hours_worked"),val(m,"status"));}
    private void pdfDetailRows(HttpServletResponse res,List<String> headers,List<Map<String,Object>> rows,String period)throws IOException{try(var doc=new PDDocument()){var normal=new PDType1Font(Standard14Fonts.FontName.HELVETICA);var bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);var page=new PDPage(new PDRectangle(792,612));doc.addPage(page);var s=new PDPageContentStream(doc,page);float y=line(s,bold,12,575,"Attendance report - "+period);y=line(s,normal,7,y,String.join(" | ",headers));for(var row:rows){if(y<35){s.close();page=new PDPage(new PDRectangle(792,612));doc.addPage(page);s=new PDPageContentStream(doc,page);y=575;}y=line(s,normal,8,y,ascii(String.join(" | ",attendanceDetailValues(row))));}s.close();doc.save(res.getOutputStream());}}
    private void xlsxRows(HttpServletResponse res,List<String> headers,List<Map<String,Object>> rows)throws IOException{try(var z=new ZipOutputStream(res.getOutputStream(),StandardCharsets.UTF_8)){part(z,"[Content_Types].xml","<?xml version=\"1.0\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");part(z,"_rels/.rels","<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");part(z,"xl/workbook.xml","<?xml version=\"1.0\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"Attendance\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");part(z,"xl/_rels/workbook.xml.rels","<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");z.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));StringBuilder x=new StringBuilder("<?xml version=\"1.0\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");sheetRow(x,1,headers);for(int i=0;i<rows.size();i++)sheetRow(x,i+2,attendanceValues(rows.get(i)));x.append("</sheetData></worksheet>");z.write(x.toString().getBytes(StandardCharsets.UTF_8));z.closeEntry();}}
    private void pdfRows(HttpServletResponse res,List<String> headers,List<Map<String,Object>> rows,String month)throws IOException{try(var doc=new PDDocument()){var normal=new PDType1Font(Standard14Fonts.FontName.HELVETICA);var bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);var page=new PDPage(new PDRectangle(792,612));doc.addPage(page);var s=new PDPageContentStream(doc,page);float y=line(s,bold,12,575,"Monthly attendance report - "+month);y=line(s,normal,7,y,String.join(" | ",headers));for(var row:rows){if(y<35){s.close();page=new PDPage(new PDRectangle(792,612));doc.addPage(page);s=new PDPageContentStream(doc,page);y=575;}y=line(s,normal,8,y,ascii(String.join(" | ",attendanceValues(row))));}s.close();doc.save(res.getOutputStream());}}

    private long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try { long parsed=Long.parseLong(value); if(parsed<0)throw new NumberFormatException(); return parsed; }
        catch(NumberFormatException ex){throw new IllegalArgumentException("Choose a valid record.");}
    }

    private String safeTab(String tab) {
        return tab == null || tab.isBlank() ? "dashboard" : tab;
    }

    private String adminActionRedirect(HttpServletRequest request, String action) {
        String tab = safeTab(request.getParameter("tab"));
        StringBuilder url = new StringBuilder(request.getContextPath()).append("/admin/portal?tab=").append(tab);
        if ("nursing".equals(tab) && java.util.Set.of("setAttendanceStatus", "editAttendance", "deleteAttendance").contains(action)) {
            for (String key : new String[]{"reportMode", "day", "from", "to", "staffUserId", "role", "reportStatus"}) {
                String value = request.getParameter(key);
                if (value != null && !value.isBlank()) url.append('&').append(key).append('=').append(java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        return url.append("&success=1").toString();
    }
    private void exportPatients(HttpServletRequest request, HttpServletResponse response) throws IOException {
        User user = (User) request.getSession(false).getAttribute("currentUser");
        if (user == null || user.getRole() != UserRole.ADMIN) { response.sendError(HttpServletResponse.SC_FORBIDDEN); return; }
        try {
            List<Map<String, Object>> patients = dao.patients();
            response.setHeader("Cache-Control", "no-store");
            switch (request.getParameter("export").toLowerCase()) {
                case "csv" -> { response.setContentType("text/csv;charset=UTF-8"); response.setHeader("Content-Disposition", "attachment; filename=patients.csv"); csv(response, patients); }
                case "xlsx" -> { response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"); response.setHeader("Content-Disposition", "attachment; filename=patients.xlsx"); xlsx(response, patients); }
                case "pdf" -> { response.setContentType("application/pdf"); response.setHeader("Content-Disposition", "attachment; filename=patients.pdf"); pdf(response, patients); }
                default -> response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose xlsx, csv, or pdf.");
            }
        } catch (SQLException ex) {
            LOG.log(Level.WARNING, "Patient export failed", ex);
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Patient export is temporarily unavailable.");
        }
    }

    private void exportAppointments(HttpServletRequest request, HttpServletResponse response) throws IOException {
        User user = request.getSession(false) == null ? null : (User) request.getSession(false).getAttribute("currentUser");
        if (user == null || !"ACTIVE".equals(user.getStatus())) { response.sendError(HttpServletResponse.SC_FORBIDDEN); return; }
        List<String> headers = List.of("Appointment ID", "Date and time", "Patient ID", "Patient name", "Patient email", "Patient phone", "Doctor", "Department", "Reason", "Status");
        try {
            List<Map<String, Object>> appointments;
            if (user.getRole() == UserRole.ADMIN) {
                if (!dao.isActiveAdmin(user.getUserId())) { response.sendError(HttpServletResponse.SC_FORBIDDEN); return; }
                appointments = dao.appointmentExportRows();
            } else if (user.getRole() == UserRole.DOCTOR) {
                appointments = dao.appointmentExportRowsForDoctor(user.getUserId());
            } else {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            String format = request.getParameter("format");
            if (format == null) { response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose pdf, xlsx, or csv."); return; }
            String scope = user.getRole() == UserRole.ADMIN ? "all" : "assigned";
            response.setHeader("Cache-Control", "no-store, max-age=0");
            response.setHeader("X-Content-Type-Options", "nosniff");
            List<List<String>> rows = new java.util.ArrayList<>();
            for (Map<String, Object> appointment : appointments) rows.add(appointmentValues(appointment));
            switch (format.toLowerCase()) {
                case "csv" -> {
                    response.setContentType("text/csv;charset=UTF-8");
                    response.setHeader("Content-Disposition", "attachment; filename=\"appointments-" + scope + ".csv\"");
                    writeAppointmentCsv(response, headers, rows);
                }
                case "xlsx" -> {
                    response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                    response.setHeader("Content-Disposition", "attachment; filename=\"appointments-" + scope + ".xlsx\"");
                    writeAppointmentXlsx(response, headers, rows);
                }
                case "pdf" -> {
                    response.setContentType("application/pdf");
                    response.setHeader("Content-Disposition", "attachment; filename=\"appointments-" + scope + ".pdf\"");
                    writeAppointmentPdf(response, headers, rows);
                }
                default -> response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Choose pdf, xlsx, or csv.");
            }
        } catch (SQLException ex) {
            LOG.log(Level.WARNING, "Appointment export failed", ex);
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Appointment export is temporarily unavailable.");
        }
    }

    private List<String> appointmentValues(Map<String, Object> row) {
        List<String> values = new java.util.ArrayList<>();
        for (String key : List.of("appointment_id", "appointment_time", "patient_id", "patient_name", "patient_email", "patient_phone", "doctor_name", "department", "reason", "status")) {
            Object value = row.get(key);
            values.add(value == null ? "" : String.valueOf(value));
        }
        return values;
    }

    private void writeAppointmentCsv(HttpServletResponse response, List<String> headers, List<List<String>> rows) throws IOException {
        PrintWriter out = response.getWriter();
        out.write('\ufeff');
        csvRow(out, headers);
        for (List<String> row : rows) csvRow(out, row);
        out.flush();
    }

    private void writeAppointmentXlsx(HttpServletResponse response, List<String> headers, List<List<String>> rows) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream(), StandardCharsets.UTF_8)) {
            part(zip, "[Content_Types].xml", "<?xml version=\"1.0\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");
            part(zip, "_rels/.rels", "<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            part(zip, "xl/workbook.xml", "<?xml version=\"1.0\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"Appointments\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            part(zip, "xl/_rels/workbook.xml.rels", "<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            StringBuilder sheet = new StringBuilder("<?xml version=\"1.0\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
            sheetRow(sheet, 1, headers);
            for (int i = 0; i < rows.size(); i++) sheetRow(sheet, i + 2, rows.get(i));
            sheet.append("</sheetData></worksheet>");
            zip.write(sheet.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    private void writeAppointmentPdf(HttpServletResponse response, List<String> headers, List<List<String>> rows) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDType1Font normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDPage page = new PDPage(new PDRectangle(PDRectangle.LETTER.getHeight(), PDRectangle.LETTER.getWidth()));
            document.addPage(page);
            PDPageContentStream stream = new PDPageContentStream(document, page);
            float y = 570;
            y = line(stream, bold, 12, y, "Smart Hospital Management System - Appointment Export");
            y = line(stream, normal, 7, y, String.join(" | ", headers)) - 5;
            for (List<String> row : rows) {
                String text = ascii(String.join(" | ", row));
                for (int offset = 0; offset < Math.max(1, text.length()); offset += 150) {
                    if (y < 35) {
                        stream.close();
                        page = new PDPage(new PDRectangle(PDRectangle.LETTER.getHeight(), PDRectangle.LETTER.getWidth()));
                        document.addPage(page);
                        stream = new PDPageContentStream(document, page);
                        y = 570;
                    }
                    y = line(stream, normal, 7, y, text.substring(offset, Math.min(offset + 150, text.length())));
                }
                y -= 3;
            }
            stream.close();
            document.save(response.getOutputStream());
        }
    }

    private List<String> values(Map<String,Object> p) {
        return List.of(val(p,"patient_id"), val(p,"full_name"), val(p,"email"), val(p,"phone"), val(p,"status"), val(p,"date_of_birth"), val(p,"gender"), val(p,"blood_group"), val(p,"address"), val(p,"emergency_contact"));
    }
    private String val(Map<String,Object> p, String k) { Object v=p.get(k); return v==null?"":String.valueOf(v); }

    private void csv(HttpServletResponse res, List<Map<String,Object>> patients) throws IOException {
        var out=res.getWriter(); out.write('\ufeff'); csvRow(out,HEADERS);
        for(var p:patients) csvRow(out,values(p)); out.flush();
    }
    private void csvRow(PrintWriter out,List<String> values) {
        for(int i=0;i<values.size();i++) { if(i>0) out.write(','); String v=values.get(i); if(!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0))>=0) v="'"+v; out.write('"'); out.write(v.replace("\"","\"\"")); out.write('"'); }
        out.write("\r\n");
    }

    private void xlsx(HttpServletResponse res,List<Map<String,Object>> patients) throws IOException {
        try(var z=new ZipOutputStream(res.getOutputStream(),StandardCharsets.UTF_8)) {
            part(z,"[Content_Types].xml","<?xml version=\"1.0\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");
            part(z,"_rels/.rels","<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            part(z,"xl/workbook.xml","<?xml version=\"1.0\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"Patients\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            part(z,"xl/_rels/workbook.xml.rels","<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
            z.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml")); var x=new StringBuilder("<?xml version=\"1.0\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
            sheetRow(x,1,HEADERS); for(int i=0;i<patients.size();i++) sheetRow(x,i+2,values(patients.get(i))); x.append("</sheetData></worksheet>"); z.write(x.toString().getBytes(StandardCharsets.UTF_8)); z.closeEntry();
        }
    }
    private void part(ZipOutputStream z,String name,String data) throws IOException { z.putNextEntry(new ZipEntry(name)); z.write(data.getBytes(StandardCharsets.UTF_8)); z.closeEntry(); }
    private void sheetRow(StringBuilder x,int r,List<String> vals) { x.append("<row r=\"").append(r).append("\">"); for(int i=0;i<vals.size();i++) x.append("<c r=\"").append(col(i+1)).append(r).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(xml(vals.get(i))).append("</t></is></c>"); x.append("</row>"); }
    private String col(int n) { StringBuilder s=new StringBuilder(); while(n>0){s.insert(0,(char)('A'+(n-1)%26));n=(n-1)/26;} return s.toString(); }
    private String xml(String s) { return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;"); }

    private void pdf(HttpServletResponse res,List<Map<String,Object>> patients) throws IOException {
        try(var doc=new PDDocument()) {
            var normal=new PDType1Font(Standard14Fonts.FontName.HELVETICA); var bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            var page=new PDPage(new PDRectangle(792,612)); doc.addPage(page); var stream=new PDPageContentStream(doc,page); float y=575;
            y=line(stream,bold,12,y,"Smart Hospital Management System - Patient Export"); y=line(stream,normal,7,y,String.join(" | ",HEADERS));
            for(var p:patients){
                String text=ascii(String.join(" | ",values(p)));
                for(int offset=0;offset<Math.max(1,text.length());offset+=155){
                    if(y<35){stream.close();page=new PDPage(new PDRectangle(792,612));doc.addPage(page);stream=new PDPageContentStream(doc,page);y=575;}
                    y=line(stream,normal,7,y,text.substring(offset,Math.min(offset+155,text.length())));
                }
            }
            stream.close(); doc.save(res.getOutputStream());
        }
    }
    private float line(PDPageContentStream s,PDType1Font f,float size,float y,String text) throws IOException { s.beginText();s.setFont(f,size);s.newLineAtOffset(28,y);s.showText(text);s.endText();return y-13; }
    private String ascii(String s) { return s.replaceAll("[^\\x20-\\x7E]","?"); }
}
