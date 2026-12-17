package dev.anchorlight.kringlecrate;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.command.ConsoleCommandSenderMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** /kc status, /kc reload, /kc wishlist view [player], and giver tracking behind them. */
class AdminToolsTest extends KringleTestBase {

    private PlayerMock admin() {
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        return admin;
    }

    // -------------------------------------------------------------- status

    @Test
    void statusCountsGiversAndNamesWhoHasNotGiven() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        PlayerMock carol = server.addPlayer("Carol");
        joinAll(Phase.REVEAL, alice, bob, carol);
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND));
        alice.performCommand("kc submit");

        PlayerMock admin = admin();
        admin.performCommand("kc status");
        String said = drain(admin);

        assertTrue(said.contains("stage: gifting"), said);
        assertTrue(said.contains("Participants: 3, pairings generated: yes"), said);
        assertTrue(said.contains("Sent a gift: 1/3"), said);
        assertTrue(said.contains("Not yet given: Bob, Carol"), said);
        assertTrue(said.contains("Gifts waiting to be redeemed: 1 for 1 player(s)"), said);
    }

    @Test
    void statusKeepsCountingGiversAfterGiftsAreRedeemed() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND));
        alice.performCommand("kc submit");
        phase(Phase.REDEMPTION);
        bob.performCommand("kc redeem all");

        PlayerMock admin = admin();
        admin.performCommand("kc status");
        String said = drain(admin);
        assertTrue(said.contains("Sent a gift: 1/2"), said);
        assertTrue(said.contains("Gifts waiting to be redeemed: 0"), said);
    }

    @Test
    void statusIsReadOnly() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        PlayerMock admin = admin();
        admin.performCommand("kc status");
        assertTrue(drain(admin).contains("pairings generated: no"));
        assertFalse(plugin.getGiftStore().contains("assignments"), "status must not generate pairings");
    }

    @Test
    void statusWorksFromConsoleButNotForPlayers() {
        ConsoleCommandSenderMock console = server.getConsoleSender();
        server.dispatchCommand(console, "kc status");
        assertTrue(console.nextMessage().contains("KringleCrate status"));

        PlayerMock player = server.addPlayer("Player");
        player.performCommand("kc status");
        assertTrue(drain(player).contains("do not have permission"));
    }

    @Test
    void failedSaveDoesNotCountAsGiven() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        recipientOf(alice);
        breakSaves();
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND));
        alice.performCommand("kc submit");
        assertFalse(plugin.getGiftManager().hasGiven(alice.getUniqueId()));
    }

    // -------------------------------------------------------------- reload

    @Test
    void reloadPicksUpEditedConfigWithoutARestart() throws Exception {
        File configFile = new File(plugin.getDataFolder(), "config.yml");
        YamlConfiguration onDisk = YamlConfiguration.loadConfiguration(configFile);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).withNano(0);
        onDisk.set("event-timezone", "UTC");
        onDisk.set("reveal-date", now.minusDays(3).toString());
        onDisk.set("redemption-start", now.minusDays(2).toString());
        onDisk.set("redemption-end", now.minusDays(1).toString());
        onDisk.save(configFile);
        assertEquals("sign-ups", plugin.getSchedule().stage().label(), "edits on disk are not live yet");

        PlayerMock admin = admin();
        admin.performCommand("kc reload");

        assertTrue(drain(admin).contains("Reloaded config.yml and messages.yml. Event stage: ended"));
        assertEquals("ended", plugin.getSchedule().stage().label());
    }

    @Test
    void reloadPicksUpEditedMessages() throws Exception {
        File messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        YamlConfiguration onDisk = YamlConfiguration.loadConfiguration(messagesFile);
        onDisk.set("no-permission", "<red>Nope.");
        onDisk.save(messagesFile);

        server.dispatchCommand(server.getConsoleSender(), "kc reload");

        PlayerMock player = server.addPlayer("Player");
        player.performCommand("kc reset confirm");
        assertTrue(drain(player).contains("Nope."));
    }

    @Test
    void reloadIsAdminOnly() {
        PlayerMock player = server.addPlayer("Player");
        player.performCommand("kc reload");
        assertTrue(drain(player).contains("do not have permission"));
    }

    // --------------------------------------------------- admin wishlist view

    @Test
    void adminCanViewAParticipantsWishlistByName() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.SIGNUP, alice);
        alice.performCommand("kc wishlist add a cosy hat");

        PlayerMock admin = admin();
        admin.performCommand("kc wishlist view alice");
        String said = drain(admin);
        assertTrue(said.contains("Wishlist for Alice"), said);
        assertTrue(said.contains("a cosy hat"), said);
    }

    @Test
    void adminViewOfAnEmptyListOrUnknownPlayer() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.SIGNUP, alice);
        PlayerMock admin = admin();

        admin.performCommand("kc wishlist view Alice");
        assertTrue(drain(admin).contains("Alice has not added any wishlist items yet"));

        admin.performCommand("kc wishlist view Nobody");
        assertTrue(drain(admin).contains("No participant named Nobody"));
    }

    @Test
    void playersCannotViewOtherWishlists() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.SIGNUP, alice, bob);
        alice.performCommand("kc wishlist add a secret thing");
        drain(alice);

        bob.performCommand("kc wishlist view Alice");
        String said = drain(bob);
        assertTrue(said.contains("do not have permission"), said);
        assertFalse(said.contains("a secret thing"));
    }

    @Test
    void adminTabCompletesParticipantNames() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.SIGNUP, alice, bob);
        PlayerMock admin = admin();
        assertEquals(java.util.List.of("Alice"),
                server.getCommandTabComplete(admin, "kc wishlist view a"));
        assertTrue(server.getCommandTabComplete(bob, "kc wishlist view a").isEmpty(),
                "players get no name list");
    }
}
