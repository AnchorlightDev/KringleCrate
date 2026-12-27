package dev.anchorlight.kringlecrate.utils;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CountdownTest {

    @Test
    void showsTheTwoLargestUnits() {
        assertEquals("2 days 4 hours", EventSchedule.countdown(Duration.ofHours(52).plusMinutes(30)));
        assertEquals("1 day", EventSchedule.countdown(Duration.ofDays(1).plusMinutes(59)));
        assertEquals("1 hour 1 minute", EventSchedule.countdown(Duration.ofMinutes(61)));
        assertEquals("3 hours", EventSchedule.countdown(Duration.ofHours(3)));
        assertEquals("5 minutes", EventSchedule.countdown(Duration.ofMinutes(5)));
        assertEquals("less than a minute", EventSchedule.countdown(Duration.ofSeconds(59)));
    }
}
