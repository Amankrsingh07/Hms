package com.shms.util;

import com.shms.dao.AppDao;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Sends one reminder about 24 hours before an upcoming active appointment. */
@WebListener
public class AppointmentReminderListener implements ServletContextListener {
    private static final Logger LOG = Logger.getLogger(AppointmentReminderListener.class.getName());
    private final Set<Long> sentThisRun = ConcurrentHashMap.newKeySet();
    private ScheduledExecutorService executor;

    @Override public void contextInitialized(ServletContextEvent event) {
        if (!EmailNotificationService.configured()) {
            LOG.info("Appointment email reminders are disabled until SHMS_SMTP_HOST and SHMS_SMTP_FROM are configured.");
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "shms-appointment-reminders"); thread.setDaemon(true); return thread;
        });
        executor.scheduleWithFixedDelay(this::sendDue, 1, 10, TimeUnit.MINUTES);
    }

    private void sendDue() {
        try {
            LocalDateTime now = LocalDateTime.now();
            for (var appointment : new AppDao().appointmentsDueForReminder()) {
                long id = ((Number) appointment.get("appointment_id")).longValue();
                if (!sentThisRun.add(id)) continue;
                try {
                    EmailNotificationService.reminder(String.valueOf(appointment.get("patient_email")),
                            String.valueOf(appointment.get("patient_name")), (LocalDateTime) appointment.get("appointment_time"),
                            String.valueOf(appointment.get("doctor_name")));
                } catch (Exception mailError) { sentThisRun.remove(id); LOG.log(Level.WARNING, "Appointment reminder email could not be sent", mailError); }
            }
        } catch (Exception error) { LOG.log(Level.WARNING, "Appointment reminder scan failed", error); }
    }

    @Override public void contextDestroyed(ServletContextEvent event) { if (executor != null) executor.shutdownNow(); }
}
