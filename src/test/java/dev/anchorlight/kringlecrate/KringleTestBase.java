package dev.anchorlight.kringlecrate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Boots the real plugin on MockBukkit, with helpers for the event schedule, chat and storage. */
public abstract class KringleTestBase {

    protected ServerMock server;
    protected KringleCrate plugin;

    /** Where "now" sits in the event, as day offsets for reveal, redemption start and end. */
    public enum Phase {
        SIGNUP(1, 2, 3),
        REVEAL(-1, 1, 2),
        REDEMPTION(-2, -1, 1),
        ENDED(-3, -2, -1);

        final int reveal;
        final int start;
        final int end;

        Phase(int reveal, int start, int end) {
            this.reveal = reveal;
            this.start = start;
            this.end = end;
        }
    }

    @BeforeEach
    void bootPlugin() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(KringleCrate.class);
        server.getScheduler().performOneTick();
        phase(Phase.SIGNUP);
    }

    @AfterEach
    void shutDown() {
        MockBukkit.unmock();
    }

    protected void phase(Phase phase) {
        DateTimeFormatter iso = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).withNano(0);
        plugin.getConfig().set("event-timezone", "UTC");
        plugin.getConfig().set("reveal-date", now.plusDays(phase.reveal).format(iso));
        plugin.getConfig().set("redemption-start", now.plusDays(phase.start).format(iso));
        plugin.getConfig().set("redemption-end", now.plusDays(phase.end).format(iso));
    }

    /** Joins each player during sign-up, then moves the clock to {@code phase}. */
    protected void joinAll(Phase phase, PlayerMock... players) {
        phase(Phase.SIGNUP);
        for (PlayerMock player : players) {
            assertTrue(player.performCommand("kc join"));
        }
        for (PlayerMock player : players) {
            drain(player);
        }
        phase(phase);
    }

    /** Every message the player has been sent since the last drain, as plain text. */
    protected static String drain(PlayerMock player) {
        StringBuilder out = new StringBuilder();
        Component next;
        while ((next = player.nextComponentMessage()) != null) {
            out.append(PlainTextComponentSerializer.plainText().serialize(next)).append('\n');
        }
        return out.toString();
    }

    /** The recipient the plugin assigned to {@code giver}, generating assignments if needed. */
    protected UUID recipientOf(PlayerMock giver) {
        plugin.getParticipantManager().ensureAssignments();
        String id = plugin.getParticipantManager().getAssignedPlayer(giver.getUniqueId().toString());
        return id == null ? null : UUID.fromString(id);
    }

    protected PlayerMock online(UUID id) {
        return (PlayerMock) server.getPlayer(id);
    }

    /**
     * Makes every later gifts.yml save fail, the way a full disk or a permissions problem would:
     * gifts.yml becomes a directory, so the write throws and YamlStore.save() returns false.
     */
    protected void breakSaves() {
        File file = plugin.getGiftStore().file();
        file.delete();
        assertTrue(file.mkdirs(), "could not replace gifts.yml with a directory");
    }

    protected void repairSaves() {
        plugin.getGiftStore().file().delete();
    }

    protected FakeEconomy attachEconomy() {
        FakeEconomy economy = new FakeEconomy();
        plugin.getEconomyService().attach(economy.economy);
        return economy;
    }

    /** A Vault economy with real balances, so tests assert money moved rather than that a mock was called. */
    public static final class FakeEconomy {
        public final Economy economy = mock(Economy.class);
        private final Map<UUID, Double> balances = new HashMap<>();
        public boolean failDeposits;

        FakeEconomy() {
            when(economy.has(any(OfflinePlayer.class), anyDouble()))
                    .thenAnswer(i -> balance(i.getArgument(0)) >= (double) i.getArgument(1));
            when(economy.withdrawPlayer(any(OfflinePlayer.class), anyDouble())).thenAnswer(i -> {
                OfflinePlayer player = i.getArgument(0);
                double amount = i.getArgument(1);
                if (balance(player) < amount) {
                    return new EconomyResponse(0, balance(player), EconomyResponse.ResponseType.FAILURE, "insufficient");
                }
                balances.put(player.getUniqueId(), balance(player) - amount);
                return new EconomyResponse(amount, balance(player), EconomyResponse.ResponseType.SUCCESS, null);
            });
            when(economy.depositPlayer(any(OfflinePlayer.class), anyDouble())).thenAnswer(i -> {
                OfflinePlayer player = i.getArgument(0);
                double amount = i.getArgument(1);
                if (failDeposits) {
                    return new EconomyResponse(0, balance(player), EconomyResponse.ResponseType.FAILURE, "down");
                }
                balances.put(player.getUniqueId(), balance(player) + amount);
                return new EconomyResponse(amount, balance(player), EconomyResponse.ResponseType.SUCCESS, null);
            });
            when(economy.format(anyDouble()))
                    .thenAnswer(i -> String.format(Locale.ROOT, "%.2f coins", (double) i.getArgument(0)));
        }

        public double balance(OfflinePlayer player) {
            return balances.getOrDefault(player.getUniqueId(), 0.0);
        }

        public void set(OfflinePlayer player, double amount) {
            balances.put(player.getUniqueId(), amount);
        }
    }

    protected static List<String> lines(String text) {
        return new ArrayList<>(List.of(text.split("\n")));
    }
}
