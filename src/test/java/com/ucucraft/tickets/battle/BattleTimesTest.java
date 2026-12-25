package com.ucucraft.tickets.battle;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class BattleTimesTest {
    private static final ZoneId KYIV = ZoneId.of("Europe/Kyiv");

    private static long at(int year, int month, int day, int hour, int minute) {
        return LocalDateTime.of(year, month, day, hour, minute).atZone(KYIV).toInstant().toEpochMilli();
    }

    @Test void readsTheNextSuchDay() {
        long now = at(2026, 12, 30, 15, 0);
        assertEquals(at(2026, 12, 31, 20, 0), BattleTimes.parse("31.12", "20:00", now, KYIV));
        assertEquals(at(2027, 1, 2, 18, 30), BattleTimes.parse("2.1", "18:30", now, KYIV), "past New Year");
        assertEquals(at(2026, 12, 30, 9, 0), BattleTimes.parse("30.12", "9:00", now, KYIV), "today stays today, for Countries to refuse");
    }

    @Test void refusesWhatIsNoTime() {
        long now = at(2026, 12, 30, 15, 0);
        for (String[] bad : new String[][] {{"31.02", "20:00"}, {"29.02", "20:00"}, {"31.12", "24:00"}, {"31.13", "20:00"},
                {"31/12", "20:00"}, {"31.12", "20"}, {"завтра", "20:00"}, {"0.1", "20:00"}}) {
            assertNull(BattleTimes.parse(bad[0], bad[1], now, KYIV), bad[0] + " " + bad[1]);
        }
    }
}
