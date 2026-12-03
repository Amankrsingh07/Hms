package com.shms.util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public final class Database {
    private Database() { }

    public static Connection getConnection() throws SQLException {
        String url = required("SHMS_DB_URL");
        String user = required("SHMS_DB_USER");
        String password = required("SHMS_DB_PASSWORD");
        return DriverManager.getConnection(url, user, password);
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required environment configuration: " + name);
        }
        return value;
    }
}
