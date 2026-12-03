package com.shms.controller;

import com.shms.dao.AppDao;
import com.shms.model.User;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

@WebServlet("/report/download")
public class ReportDownloadServlet extends HttpServlet {
    private final AppDao dao = new AppDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        User user = (User) request.getSession(false).getAttribute("currentUser");
        try {
            long id = Long.parseLong(request.getParameter("id"));
            Map<String, Object> report = dao.reportForUser(id, user.getUserId(), user.getRole().name());
            if (report.isEmpty()) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; }
            String stored = String.valueOf(report.get("stored_file_name"));
            if (!stored.matches("[0-9a-fA-F-]{36}\\.(pdf|jpg|png)")) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; }
            String configured = System.getenv("SHMS_REPORT_DIR");
            Path dir = Path.of(configured == null || configured.isBlank()
                    ? Path.of(System.getProperty("user.home"), "shms-private-reports").toString() : configured).toAbsolutePath().normalize();
            Path file = dir.resolve(stored).normalize();
            if (!file.getParent().equals(dir) || !Files.isRegularFile(file)) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return; }
            String name = String.valueOf(report.get("file_name")).replaceAll("[\\r\\n\\\"]", "_");
            response.setContentType(String.valueOf(report.get("content_type")));
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Content-Disposition", "attachment; filename=\"report\"; filename*=UTF-8''" + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20"));
            response.setContentLengthLong(Files.size(file));
            Files.copy(file, response.getOutputStream());
        } catch (NumberFormatException ex) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        } catch (SQLException ex) {
            throw new IOException("Unable to retrieve report", ex);
        }
    }
}
