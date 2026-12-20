package dev.anchorlight.kringlecrate;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginReminderTest extends KringleTestBase {

    /** Fires a join as if the player had just logged back in, then lets the delayed reminder run. */
    private String rejoin(PlayerMock player) {
        drain(player);
        server.getPluginManager().callEvent(new PlayerJoinEvent(player, (Component) null));
        String early = drain(player);
        assertEquals("", early, "the reminder is delayed past the server's own join messages");
        server.getScheduler().performTicks(40);
        return drain(player);
    }

    @Test
    void signUpWithEmptyWishlistAsksForIdeas() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.SIGNUP, alice);
        assertTrue(rejoin(alice).contains("your wishlist is empty"));
    }

    @Test
    void signUpWithAWishlistSaysWhenTheRevealIs() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.SIGNUP, alice);
        alice.performCommand("kc wishlist add cake");
        assertTrue(rejoin(alice).contains("recipients are revealed on"));
    }

    @Test
    void giftingWithoutAGiftSentNudgesToGive() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        assertTrue(rejoin(alice).contains("you haven't sent a gift yet"));
    }

    @Test
    void giftingAfterGivingSaysNothing() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND));
        alice.performCommand("kc submit");
        assertEquals("", rejoin(alice));
    }

    @Test
    void giftingAloneSaysNothingSinceThereIsNoRecipient() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.REVEAL, alice);
        assertEquals("", rejoin(alice));
    }

    @Test
    void redemptionCountsWaitingGifts() {
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REDEMPTION, bob);
        String id = bob.getUniqueId().toString();
        plugin.getGiftManager().saveGiftSubmission(id, "Alice", new ItemStack(Material.DIAMOND));
        plugin.getGiftManager().saveGiftSubmission(id, "Carol", new ItemStack(Material.CAKE));
        assertTrue(rejoin(bob).contains("you have 2 gift(s) waiting"));
    }

    @Test
    void redemptionWithNothingWaitingSaysNothing() {
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REDEMPTION, bob);
        assertEquals("", rejoin(bob));
    }

    @Test
    void afterTheEventSaysNothing() {
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.ENDED, bob);
        assertEquals("", rejoin(bob));
    }

    @Test
    void backfillFixesGiftsSubmittedWithoutGiversTracking() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);

        // Simulate a gift saved by the old 3-param overload (no sender UUID, no givers entry).
        UUID recipientId = recipientOf(alice);
        plugin.getGiftManager().saveGiftSubmission(recipientId.toString(), "Alice", new ItemStack(Material.DIAMOND));
        assertTrue(!plugin.getGiftManager().hasGiven(alice.getUniqueId()),
                "3-param overload should not add to givers list");

        plugin.getGiftManager().backfillGivers();
        assertTrue(plugin.getGiftManager().hasGiven(alice.getUniqueId()),
                "backfill should match by sender name and add to givers list");
        assertEquals("", rejoin(alice), "reminder should be silent after backfill");
    }

    @Test
    void nonParticipantsAreLeftAlone() {
        PlayerMock outsider = server.addPlayer("Outsider");
        assertEquals("", rejoin(outsider));
    }

    @Test
    void remindersCanBeSwitchedOff() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.SIGNUP, alice);
        plugin.getConfig().set("login-reminders", false);
        assertEquals("", rejoin(alice));
    }

    @Test
    void remindersNeverGeneratePairings() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        rejoin(alice);
        assertTrue(!plugin.getGiftStore().contains("assignments"));
    }
}
