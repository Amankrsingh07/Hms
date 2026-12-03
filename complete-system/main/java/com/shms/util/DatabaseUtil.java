package com.shms.util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLException;

public final class DatabaseUtil {
    private DatabaseUtil() { }

    public static Connection getConnection() throws SQLException {
        String url = kolkataTimeZoneUrl(required("SHMS_DB_URL"));
        String user = required("SHMS_DB_USER");
        String password = required("SHMS_DB_PASSWORD");
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new SQLException("MySQL JDBC driver is missing from the application runtime.", e);
        }
        return DriverManager.getConnection(url, user, password);
    }

    /** Keep MySQL TIMESTAMP values aligned with the hospital machine's India local time. */
    private static String kolkataTimeZoneUrl(String url) {
        String normalized = url.replaceAll("(?i)([?&])serverTimezone=[^&]*", "$1")
                .replaceAll("(?i)([?&])connectionTimeZone=[^&]*", "$1")
                .replaceAll("\\?&", "?")
                .replaceAll("&&+", "&");
        if (normalized.endsWith("?") || normalized.endsWith("&")) return normalized + "connectionTimeZone=Asia/Kolkata";
        return normalized + (normalized.contains("?") ? "&" : "?") + "connectionTimeZone=Asia/Kolkata";
    }

    private static String required(String name) throws SQLException {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new SQLNonTransientConnectionException("Missing required environment configuration: " + name);
        }
        return value;
    }
}
