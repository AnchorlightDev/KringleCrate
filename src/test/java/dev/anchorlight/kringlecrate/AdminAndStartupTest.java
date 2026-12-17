package dev.anchorlight.kringlecrate;

import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.command.ConsoleCommandSenderMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import net.milkbowl.vault.economy.Economy;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** /kc reset, plugin start-up guards and economy discovery. */
class AdminAndStartupTest extends KringleTestBase {

    private void seedEventData() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        plugin.getParticipantManager().addParticipant(a);
        plugin.getParticipantManager().addParticipant(b);
        plugin.getWishlistManager().addItem(a, "cake");
        plugin.getParticipantManager().ensureAssignments();
    }

    // --------------------------------------------------------------- reset

    @Test
    void resetNeedsExplicitConfirmation() {
        seedEventData();
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        admin.performCommand("kc reset");
        assertTrue(drain(admin).contains("/kc reset confirm"));
        assertEquals(2, plugin.getParticipantManager().getParticipants().size());
    }

    @Test
    void resetConfirmWipesEverything() {
        seedEventData();
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        admin.performCommand("kc reset confirm");
        assertTrue(drain(admin).contains("has been reset"));
        assertTrue(plugin.getParticipantManager().getParticipants().isEmpty());
        assertFalse(plugin.getGiftStore().contains("assignments"));
        assertFalse(plugin.getGiftStore().contains("wishlists"));
    }

    @Test
    void resetWorksFromTheConsole() {
        seedEventData();
        ConsoleCommandSenderMock console = server.getConsoleSender();
        server.dispatchCommand(console, "kc reset confirm");
        assertTrue(plugin.getParticipantManager().getParticipants().isEmpty());
    }

    @Test
    void resetIsAdminOnly() {
        seedEventData();
        PlayerMock player = server.addPlayer("Player");
        player.performCommand("kc reset confirm");
        assertTrue(drain(player).contains("do not have permission"));
        assertEquals(2, plugin.getParticipantManager().getParticipants().size());
    }

    /** Regression: reset reported success even when gifts.yml was not written. */
    @Test
    void resetReportsAFailedSave() {
        seedEventData();
        breakSaves();
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        admin.performCommand("kc reset confirm");
        String said = drain(admin);
        assertTrue(said.contains("could not be saved"), said);
        assertFalse(said.contains("has been reset"));
    }

    // ------------------------------------------------------------- startup

    /** Regression: a corrupt gifts.yml loaded as empty and the next save wiped every player's data. */
    @Test
    void unreadableGiftsFileStopsThePluginWithoutTouchingIt() throws Exception {
        server.getPluginManager().disablePlugin(plugin);
        File file = new File(plugin.getDataFolder(), "gifts.yml");
        file.getParentFile().mkdirs();
        String corrupt = "participants:\n  - abc\n gifts: [unclosed\n";
        Files.writeString(file.toPath(), corrupt, StandardCharsets.UTF_8);

        server.getPluginManager().enablePlugin(plugin);

        assertFalse(plugin.isEnabled());
        assertEquals(corrupt, Files.readString(file.toPath(), StandardCharsets.UTF_8));
    }

    @Test
    void validGiftsFileSurvivesARestart() {
        seedEventData();
        server.getPluginManager().disablePlugin(plugin);
        server.getPluginManager().enablePlugin(plugin);
        assertTrue(plugin.isEnabled());
        assertEquals(2, plugin.getParticipantManager().getParticipants().size());
    }

    // ------------------------------------------------------------- economy

    /** Regression: an economy plugin that registered after KringleCrate enabled was never picked up. */
    @Test
    void economyRegisteredAfterStartupIsPickedUp() {
        assertFalse(plugin.getEconomyService().isAvailable());

        JavaPlugin vault = MockBukkit.createMockPlugin("Vault");
        FakeEconomy economy = new FakeEconomy();
        server.getServicesManager().register(Economy.class, economy.economy, vault, ServicePriority.Normal);

        assertTrue(plugin.getEconomyService().isAvailable());
    }
}
