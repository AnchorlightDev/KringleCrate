package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.clock.EventWindow;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * KringleCrate's three-moment schedule - reveal date, redemption start, redemption end - resolved
 * from config on every read, so an admin edit plus reload takes effect without a restart.
 *
 * <p>Parsing is delegated to StoneLib's {@link EventWindow}, which reads the raw config value as an
 * {@code Object} (so an unquoted ISO timestamp that YAML has turned into a {@code Date} still
 * parses, where {@code getString} would hand back a non-ISO {@code Date.toString()} and fail) and
 * flags an unreadable window as invalid instead of guessing.
 *
 * <p>Fail closed: when either window is invalid the event is reported as sitting in its pre-reveal
 * state - sign-ups open, nothing else - so a misconfiguration pauses the event rather than silently
 * opening reveal, submission or redemption.
 */
public final class EventSchedule {

    /** How dates are shown to players, for example "20 December 2026 00:00 AEDT". */
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("d MMMM yyyy HH:mm z");

    /**
     * Required by EventWindow, which invents an end this long after the start when it cannot read
     * one. Such a window is marked invalid, and every method here treats an invalid window as "not
     * scheduled", so this length never reaches a player.
     */
    private static final Duration FALLBACK = Duration.ofDays(7);

    /**
     * Shown in place of a date while the schedule is invalid. EventWindow invents "now" for a value
     * it cannot read, so formatting it would tell players the event opens at the current moment.
     */
    public static final String UNSET = "not scheduled yet";

    /** EventWindow logs every problem it finds; this swallows ones that were already reported. */
    private static final Logger SILENT = Logger.getAnonymousLogger();

    static {
        SILENT.setLevel(Level.OFF);
    }

    private final KringleCrate plugin;
    /** The settings last parsed for each window, so a bad date is logged once and not on every read. */
    private final Map<String, List<Object>> parsed = new HashMap<>();

    public EventSchedule(KringleCrate plugin) {
        this.plugin = plugin;
    }

    // reveal-date paired with redemption-start purely to satisfy EventWindow's start/end API; only
    // this window's start() (the reveal instant) and valid() are used.
    private EventWindow revealWindow() {
        return window("reveal-date", "redemption-start");
    }

    private EventWindow redemptionWindow() {
        return window("redemption-start", "redemption-end");
    }

    private EventWindow window(String startPath, String endPath) {
        Object start = raw(startPath);
        Object end = raw(endPath);
        // /kc reload makes a new config object, so a problem that is still there is logged again.
        List<Object> settings = Arrays.asList(plugin.getConfig(), start, end, zoneId());
        boolean seen = settings.equals(parsed.put(startPath, settings));
        return EventWindow.parse(start, end, zoneId(), FALLBACK, seen ? SILENT : plugin.getLogger());
    }

    private Object raw(String path) {
        return plugin.getConfig().get(path);
    }

    private String zoneId() {
        return plugin.getConfig().getString("event-timezone", "");
    }

    private static boolean valid(EventWindow reveal, EventWindow redemption) {
        return reveal.valid() && redemption.valid();
    }

    /** True once the reveal date has been reached. False while the schedule is invalid. */
    public boolean isRevealDay() {
        EventWindow reveal = revealWindow();
        EventWindow redemption = redemptionWindow();
        if (!valid(reveal, redemption)) {
            return false;
        }
        return !Instant.now().isBefore(reveal.start());
    }

    /** True before the reveal date. True while the schedule is invalid (pre-event, fail closed). */
    public boolean isBeforeRevealDate() {
        EventWindow reveal = revealWindow();
        EventWindow redemption = redemptionWindow();
        if (!valid(reveal, redemption)) {
            return true;
        }
        return Instant.now().isBefore(reveal.start());
    }

    /** True within the redemption window. False while the schedule is invalid. */
    public boolean isInRedemptionPeriod() {
        EventWindow reveal = revealWindow();
        EventWindow redemption = redemptionWindow();
        if (!valid(reveal, redemption)) {
            return false;
        }
        Instant now = Instant.now();
        return !now.isBefore(redemption.start()) && !now.isAfter(redemption.end());
    }

    /**
     * True once the redemption window has opened, including after it has closed. False while the
     * schedule is invalid. Used to close gift submission for good: a gift submitted after the
     * window ends could never be redeemed.
     */
    public boolean hasRedemptionStarted() {
        EventWindow reveal = revealWindow();
        EventWindow redemption = redemptionWindow();
        if (!valid(reveal, redemption)) {
            return false;
        }
        return !Instant.now().isBefore(redemption.start());
    }

    /** The event's current stage, as one value, for status output and login reminders. */
    public enum Stage {
        /** config.yml dates are missing or unreadable; behaves like sign-ups (fail closed). */
        UNSCHEDULED("not scheduled"),
        SIGNUP("sign-ups"),
        GIFTING("gifting"),
        REDEMPTION("redemption"),
        ENDED("ended");

        private final String label;

        Stage(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** The stage the event is in right now, read fresh from config.yml. */
    public Stage stage() {
        EventWindow reveal = revealWindow();
        EventWindow redemption = redemptionWindow();
        if (!valid(reveal, redemption)) {
            return Stage.UNSCHEDULED;
        }
        Instant now = Instant.now();
        if (now.isBefore(reveal.start())) {
            return Stage.SIGNUP;
        }
        if (now.isBefore(redemption.start())) {
            return Stage.GIFTING;
        }
        return now.isAfter(redemption.end()) ? Stage.ENDED : Stage.REDEMPTION;
    }

    /**
     * The time left as its two largest units, for example "2 days 4 hours". Players see the event's
     * timezone in dates, and the server cannot know theirs, so a countdown is what everyone can read
     * the same way.
     */
    static String countdown(Duration left) {
        long days = left.toDays();
        int hours = left.toHoursPart();
        int minutes = left.toMinutesPart();
        if (days > 0) {
            return unit(days, "day") + (hours > 0 ? " " + unit(hours, "hour") : "");
        }
        if (hours > 0) {
            return unit(hours, "hour") + (minutes > 0 ? " " + unit(minutes, "minute") : "");
        }
        return minutes > 0 ? unit(minutes, "minute") : "less than a minute";
    }

    private static String unit(long count, String name) {
        return count + " " + name + (count == 1 ? "" : "s");
    }

    /** " (label 2 days 4 hours)" while {@code moment} is ahead, otherwise nothing. */
    private static String suffix(String label, Instant moment) {
        Instant now = Instant.now();
        return now.isBefore(moment) ? " (" + label + " " + countdown(Duration.between(now, moment)) + ")" : "";
    }

    /** The reveal date and a countdown to it, or {@link #UNSET} while the schedule is invalid. */
    public String formattedRevealDate() {
        EventWindow reveal = revealWindow();
        if (!valid(reveal, redemptionWindow())) {
            return UNSET;
        }
        return DISPLAY.format(ZonedDateTime.ofInstant(reveal.start(), reveal.zone()))
                + suffix("in", reveal.start());
    }

    /** "start to end" and a countdown to whichever is next, or {@link #UNSET} while the schedule is invalid. */
    public String formattedRedemptionPeriod() {
        EventWindow redemption = redemptionWindow();
        if (!valid(revealWindow(), redemption)) {
            return UNSET;
        }
        String countdown = Instant.now().isBefore(redemption.start())
                ? suffix("opens in", redemption.start())
                : suffix("closes in", redemption.end());
        return DISPLAY.format(ZonedDateTime.ofInstant(redemption.start(), redemption.zone()))
                + " to "
                + DISPLAY.format(ZonedDateTime.ofInstant(redemption.end(), redemption.zone()))
                + countdown;
    }

    /** The end of redemption and a countdown to it, or {@link #UNSET} while the schedule is invalid. */
    public String formattedRedemptionEnd() {
        EventWindow redemption = redemptionWindow();
        if (!valid(revealWindow(), redemption)) {
            return UNSET;
        }
        return DISPLAY.format(ZonedDateTime.ofInstant(redemption.end(), redemption.zone()))
                + suffix("in", redemption.end());
    }
}
