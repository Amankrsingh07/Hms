package com.shms.ai;

public class RuleBasedChatbotService implements ChatbotService {
    @Override
    public String reply(String message) {
        String text = message == null ? "" : message.toLowerCase();
        if (text.contains("appointment") || text.contains("book")) {
            return "You can book an appointment from Patient Portal > Appointments. Select a doctor, date, time, and reason.";
        }
        if (text.contains("report") || text.contains("upload")) {
            return "Reports can be uploaded from Patient Portal > Reports. PDF, JPG, and PNG files are accepted for safe storage and preliminary explanation.";
        }
        if (text.contains("bed") || text.contains("admission")) {
            return "Bed allocation is managed by administrators. Patients can view their admission information on their dashboard.";
        }
        if (text.contains("doctor") || text.contains("department")) {
            return "Departments and doctors are listed on the appointment page. For urgent concerns, contact hospital staff directly.";
        }
        if (text.contains("emergency") || text.contains("chest pain") || text.contains("breath")) {
            return "If this may be an emergency, seek immediate medical help or contact emergency services. This chatbot cannot diagnose or replace a doctor.";
        }
        return "I can help with appointments, reports, departments, doctors, beds, and basic navigation. For medical decisions, please consult hospital staff.";
    }
}
