package com.shms.service;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class ChatbotServiceTest {
    private final ChatbotService chatbot = new ChatbotService();

    @Test void unknownHospitalPolicyIsNotInvented() throws Exception {
        var reply = chatbot.respond(10L, "What are visiting hours?");
        assertTrue(reply.text().contains("do not have a verified answer"));
    }

    @Test void bookingInstructionsDoNotClaimTheAssistantCreatedAnAppointment() throws Exception {
        var reply = chatbot.respond(10L, "How do I book an appointment?");
        assertTrue(reply.text().contains("cannot create bookings"));
    }
}
