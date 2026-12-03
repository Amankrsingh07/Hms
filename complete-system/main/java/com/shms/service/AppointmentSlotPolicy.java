package com.shms.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Pure scheduling rules shared by the backend slot endpoint and its tests. */
public final class AppointmentSlotPolicy {
    public static final int DURATION_MINUTES = 15;
    private AppointmentSlotPolicy() { }

    public static List<LocalTime> available(LocalDate date, LocalTime opens, LocalTime closes,
                                             LocalDateTime now, Predicate<LocalDateTime> overlaps) {
        if (date == null || opens == null || closes == null || now == null || overlaps == null || !closes.isAfter(opens)) return List.of();
        List<LocalTime> result = new ArrayList<>();
        for (LocalDateTime start=date.atTime(opens); !start.plusMinutes(DURATION_MINUTES).toLocalTime().isAfter(closes); start=start.plusMinutes(DURATION_MINUTES)) {
            if (!start.isBefore(now.plusMinutes(DURATION_MINUTES)) && !overlaps.test(start)) result.add(start.toLocalTime());
        }
        return List.copyOf(result);
    }
}
