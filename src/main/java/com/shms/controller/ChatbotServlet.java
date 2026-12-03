package com.shms.controller;

import com.shms.service.ChatbotService;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet("/chatbot")
public class ChatbotServlet extends HttpServlet {
    private static final Logger LOG = Logger.getLogger(ChatbotServlet.class.getName());
    private final ChatbotService chatbot = new ChatbotService();

    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!"PATIENT".equals(req.getSession(false).getAttribute("userRole"))) { resp.sendError(403); return; }
        String token = (String) req.getSession().getAttribute("csrfToken");
        if (token == null) { token = UUID.randomUUID().toString(); req.getSession().setAttribute("csrfToken", token); }
        req.setAttribute("csrfToken", token);
        req.getRequestDispatcher("/WEB-INF/views/patient/chatbot.jsp").forward(req, resp);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        if (!"PATIENT".equals(req.getSession(false).getAttribute("userRole"))) { resp.sendError(403); return; }
        req.setCharacterEncoding("UTF-8");
        String question = req.getParameter("question");
        if (question == null || question.length() > 1000) {
            req.setAttribute("error", "Question is required and must be 1000 characters or fewer.");
        } else {
            try {
                long userId = (Long) req.getSession(false).getAttribute("userId");
                req.setAttribute("reply", chatbot.respond(userId, question).text());
            } catch (SQLException e) {
                LOG.log(Level.WARNING, "Chatbot could not retrieve verified hospital data", e);
                req.setAttribute("error", "Verified hospital information is temporarily unavailable. Please contact hospital staff.");
            }
        }
        req.setAttribute("csrfToken", req.getSession().getAttribute("csrfToken"));
        req.setAttribute("question", question);
        req.getRequestDispatcher("/WEB-INF/views/patient/chatbot.jsp").forward(req, resp);
    }
}
