package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

public class DateUtils {

    private static final ZoneId DEFAULT_TIMEZONE = ZoneId.of("Australia/Sydney");
    private static final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("d MMMM yyyy HH:mm z"); // Standard format

    // Fail-closed sentinels. On a bad/missing config value every window must stay SHUT rather
    // than silently opening: a reveal/redemption-start far in the future is never "reached",
    // and a redemption-end far in the past is always "passed", so the event reads as closed.
    // Both are ordinary dates (not Instant.MIN/MAX) so the display formatter cannot throw.
    private static final LocalDateTime FAR_FUTURE = LocalDateTime.of(9999, 12, 31, 23, 59, 59);
    private static final LocalDateTime FAR_PAST = LocalDateTime.of(1970, 1, 1, 0, 0, 0);

    private static KringleCrate plugin;

    public DateUtils(KringleCrate plugin) {
        this.plugin = plugin;
    }

    // Get the reveal date from the config
    public static ZonedDateTime getRevealDate() {
        String dateString = plugin.getConfig().getString("reveal-date");
        try {
            return LocalDateTime.parse(dateString, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(getEventZoneId());
        } catch (Exception e) {
            plugin.getLogger().severe("Invalid reveal date format in config.yml: " + dateString
                    + ". Keeping reveal closed until it is fixed.");
            return FAR_FUTURE.atZone(getEventZoneId()); // fail closed: reveal stays shut
        }
    }

    public static boolean isRevealDay() {
        ZonedDateTime revealDate = getRevealDate();
        return !ZonedDateTime.now(getEventZoneId()).isBefore(revealDate);
    }

    public static boolean isBeforeRevealDate() {
        ZonedDateTime revealDate = getRevealDate();
        return ZonedDateTime.now(getEventZoneId()).isBefore(revealDate);
    }

    public static ZonedDateTime getRedemptionStart() {
        String startDateString = plugin.getConfig().getString("redemption-start");
        try {
            return LocalDateTime.parse(startDateString, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(getEventZoneId());
        } catch (Exception e) {
            plugin.getLogger().severe("Invalid redemption-start format in config.yml: " + startDateString
                    + ". Keeping redemption closed until it is fixed.");
            return FAR_FUTURE.atZone(getEventZoneId()); // fail closed: redemption never opens
        }
    }

    public static ZonedDateTime getRedemptionEnd() {
        String endDateString = plugin.getConfig().getString("redemption-end");
        try {
            return LocalDateTime.parse(endDateString, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atZone(getEventZoneId());
        } catch (Exception e) {
            plugin.getLogger().severe("Invalid redemption-end format in config.yml: " + endDateString
                    + ". Keeping redemption closed until it is fixed.");
            return FAR_PAST.atZone(getEventZoneId()); // fail closed: redemption never opens
        }
    }

    public static boolean isInRedemptionPeriod() {
        ZonedDateTime redemptionStart = getRedemptionStart();
        ZonedDateTime redemptionEnd = getRedemptionEnd();
        ZonedDateTime now = ZonedDateTime.now(getEventZoneId());
        return !now.isBefore(redemptionStart) && !now.isAfter(redemptionEnd);
    }

    public static String getFormattedRedemptionPeriod() {
        return getRedemptionStart().format(formatter) +
                " to " +
                getRedemptionEnd().format(formatter);
    }

    public static ZoneId getEventZoneId() {
        String timezoneId = plugin.getConfig().getString("event-timezone", DEFAULT_TIMEZONE.getId());
        try {
            return ZoneId.of(timezoneId);
        } catch (Exception e) {
            plugin.getLogger().severe("Invalid event-timezone in config.yml: " + timezoneId
                    + ". Falling back to " + DEFAULT_TIMEZONE.getId());
            return DEFAULT_TIMEZONE;
        }
    }
}
