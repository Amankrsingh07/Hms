package com.shms.util;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/** Sends password recovery codes by SMS. Email delivery is not configured. */
public final class OtpDeliveryService {
    private OtpDeliveryService() { }

    public static void sendPasswordOtp(String registeredPhone, String code) throws Exception {
        String phone = normalizeSmsPhone(registeredPhone);
        if (phone == null) throw new IllegalArgumentException("The registered mobile number is not in a supported format.");
        sendSms(phone, code);
    }

    private static String normalizeSmsPhone(String phone) {
        if (phone == null || phone.isBlank()) return null;
        String compact = phone.trim().replaceAll("[\\s().-]", "");
        if (compact.matches("\\+[1-9][0-9]{7,14}")) return compact;
        if (compact.startsWith("+")) compact = compact.substring(1);
        if (!compact.matches("[0-9]{1,20}")) return null;
        if (compact.matches("0[0-9]{10}")) compact = compact.substring(1);
        if (compact.matches("[0-9]{10}")) return "+91" + compact;
        if (compact.matches("91[0-9]{10}")) return "+" + compact;
        return null;
    }

    private static void sendSms(String phone, String code) throws Exception {
        if (!phone.matches("\\+[1-9][0-9]{7,14}")) {
            throw new IllegalArgumentException("The registered mobile number must be stored in international format, such as +919876543210.");
        }
        String accountSid = required("SHMS_TWILIO_ACCOUNT_SID");
        String apiKey = required("SHMS_TWILIO_API_KEY_SID");
        String apiSecret = required("SHMS_TWILIO_API_KEY_SECRET");
        String messagingServiceSid = env("SHMS_TWILIO_MESSAGING_SERVICE_SID", "");
        String from = env("SHMS_TWILIO_FROM", "");
        if (messagingServiceSid.isBlank() && from.isBlank()) {
            throw new IllegalStateException("Configure a Twilio messaging service SID or sender number.");
        }
        StringBuilder form = new StringBuilder("To=").append(encode(phone))
                .append("&Body=").append(encode("Smart HMS password verification code: " + code + ". Expires in 10 minutes. Do not share this code."));
        if (!messagingServiceSid.isBlank()) form.append("&MessagingServiceSid=").append(encode(messagingServiceSid));
        else form.append("&From=").append(encode(from));
        String authorization = Base64.getEncoder().encodeToString((apiKey + ":" + apiSecret).getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.twilio.com/2010-04-01/Accounts/" + accountSid + "/Messages.json"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Basic " + authorization)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<Void> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("Twilio did not accept the OTP SMS (HTTP " + response.statusCode() + ").");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing delivery configuration.");
        return value;
    }
}
