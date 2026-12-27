package dev.anchorlight.kringlecrate;

import dev.anchorlight.kringlecrate.utils.EventSchedule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventScheduleTest extends KringleTestBase {

    private EventSchedule schedule() {
        return plugin.getSchedule();
    }

    @Test
    void signUpPhaseIsBeforeRevealOnly() {
        phase(Phase.SIGNUP);
        assertTrue(schedule().isBeforeRevealDate());
        assertFalse(schedule().isRevealDay());
        assertFalse(schedule().isInRedemptionPeriod());
        assertFalse(schedule().hasRedemptionStarted());
    }

    @Test
    void revealPhaseOpensRevealButNotRedemption() {
        phase(Phase.REVEAL);
        assertFalse(schedule().isBeforeRevealDate());
        assertTrue(schedule().isRevealDay());
        assertFalse(schedule().isInRedemptionPeriod());
        assertFalse(schedule().hasRedemptionStarted());
    }

    @Test
    void redemptionPhaseIsInsideTheWindow() {
        phase(Phase.REDEMPTION);
        assertTrue(schedule().isInRedemptionPeriod());
        assertTrue(schedule().hasRedemptionStarted());
    }

    /** Regression: submission was only blocked inside the window, so it reopened after it ended. */
    @Test
    void redemptionCountsAsStartedAfterItEnds() {
        phase(Phase.ENDED);
        assertFalse(schedule().isInRedemptionPeriod());
        assertTrue(schedule().hasRedemptionStarted());
    }

    @Test
    void unreadableScheduleFailsClosedToSignUp() {
        phase(Phase.REDEMPTION);
        plugin.getConfig().set("reveal-date", "next tuesday");
        assertTrue(schedule().isBeforeRevealDate());
        assertFalse(schedule().isRevealDay());
        assertFalse(schedule().isInRedemptionPeriod());
        assertFalse(schedule().hasRedemptionStarted());
    }

    @Test
    void validScheduleFormatsRealDates() {
        plugin.getConfig().set("event-timezone", "UTC");
        plugin.getConfig().set("reveal-date", "2030-12-20T00:00:00");
        plugin.getConfig().set("redemption-start", "2030-12-25T00:00:00");
        plugin.getConfig().set("redemption-end", "2031-01-01T23:59:59");
        assertTrue(schedule().formattedRevealDate().startsWith("20 December 2030"), schedule().formattedRevealDate());
        assertTrue(schedule().formattedRedemptionPeriod().contains("25 December 2030"));
        assertTrue(schedule().formattedRedemptionPeriod().contains("1 January 2031"));
    }

    @Test
    void datesCountDownToWhateverIsNext() {
        phase(Phase.SIGNUP);
        assertTrue(schedule().formattedRevealDate().contains("(in 23 hours"), schedule().formattedRevealDate());
        assertTrue(schedule().formattedRedemptionPeriod().contains("(opens in 1 day 23 hours)"));

        phase(Phase.REDEMPTION);
        assertFalse(schedule().formattedRevealDate().contains("("), "the reveal has passed");
        assertTrue(schedule().formattedRedemptionPeriod().contains("(closes in 23 hours"));
        assertTrue(schedule().formattedRedemptionEnd().contains("(in 23 hours"));

        phase(Phase.ENDED);
        assertFalse(schedule().formattedRedemptionPeriod().contains("("));
    }

    /** Regression: an unreadable date was replaced by "now", so players were told the event opened now. */
    @Test
    void unreadableScheduleShowsNotScheduledInsteadOfNow() {
        plugin.getConfig().set("reveal-date", "next tuesday");
        assertEquals(EventSchedule.UNSET, schedule().formattedRevealDate());
        assertEquals(EventSchedule.UNSET, schedule().formattedRedemptionPeriod());
    }

    @Test
    void redemptionBeforeRevealIsTreatedAsInvalid() {
        phase(Phase.REVEAL);
        // Redemption end before its start: the window is invented, so nothing opens.
        plugin.getConfig().set("redemption-end", "2000-01-01T00:00:00");
        assertFalse(schedule().isRevealDay());
        assertTrue(schedule().isBeforeRevealDate());
    }
}
