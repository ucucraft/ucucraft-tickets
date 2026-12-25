package com.ucucraft.tickets.battle;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dates as players type them: {@code 28.12 20:00}. */
final class BattleTimes {

    private static final Pattern DATE = Pattern.compile("(\\d{1,2})\\.(\\d{1,2})");
    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})");

    private BattleTimes() {
    }

    /** Epoch millis of the next such day and time, today included, or null when it isn't one. */
    static Long parse(String date, String time, long now, ZoneId zone) {
        Matcher d = DATE.matcher(date);
        Matcher t = TIME.matcher(time);
        if (!d.matches() || !t.matches()) {
            return null;
        }
        LocalDate today = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone);
        try {
            LocalTime at = LocalTime.of(Integer.parseInt(t.group(1)), Integer.parseInt(t.group(2)));
            int day = Integer.parseInt(d.group(1));
            int month = Integer.parseInt(d.group(2));
            LocalDate on = LocalDate.of(today.getYear(), month, day);
            if (on.isBefore(today)) {
                on = LocalDate.of(today.getYear() + 1, month, day);
            }
            return on.atTime(at).atZone(zone).toInstant().toEpochMilli();
        } catch (DateTimeException e) {
            return null;
        }
    }
}
