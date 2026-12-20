package dev.anchorlight.kringlecrate;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Joining, wishlist edits and pairing used to ignore a failed save: the player was told it worked,
 * and the change vanished on the next restart. Each now undoes the change and says so.
 */
class SaveFailureTest extends KringleTestBase {

    private static final String SAVE_ERROR = "could not be saved";

    private PlayerMock alice;
    private PlayerMock bob;

    @BeforeEach
    void twoPlayers() {
        alice = server.addPlayer("Alice");
        bob = server.addPlayer("Bob");
    }

    @Test
    void joinIsNotRecordedWhenItsSaveFails() {
        breakSaves();

        alice.performCommand("kc join");

        String said = drain(alice);
        assertTrue(said.contains(SAVE_ERROR), said);
        assertFalse(said.contains("successfully joined"), said);
        assertFalse(plugin.getParticipantManager().getParticipants().contains(alice.getUniqueId().toString()));
    }

    @Test
    void wishlistAddIsUndoneWhenItsSaveFails() {
        joinAll(Phase.SIGNUP, alice);
        breakSaves();

        alice.performCommand("kc wishlist add cake");

        assertTrue(drain(alice).contains(SAVE_ERROR));
        assertTrue(plugin.getWishlistManager().getWishlist(alice.getUniqueId()).isEmpty());
    }

    @Test
    void wishlistRemoveIsUndoneWhenItsSaveFails() {
        joinAll(Phase.SIGNUP, alice);
        alice.performCommand("kc wishlist add cake");
        drain(alice);
        breakSaves();

        alice.performCommand("kc wishlist remove cake");

        assertTrue(drain(alice).contains(SAVE_ERROR));
        assertEquals(List.of("cake"), plugin.getWishlistManager().getWishlist(alice.getUniqueId()));
    }

    @Test
    void pairingsAreNotKeptWhenTheirSaveFails() {
        joinAll(Phase.REVEAL, alice, bob);
        breakSaves();

        alice.performCommand("kc reveal");

        String said = drain(alice);
        assertTrue(said.contains(SAVE_ERROR), said);
        assertFalse(said.contains("Your assigned recipient"), said);
        assertFalse(plugin.getParticipantManager().hasAssignments(),
                "unsaved pairings must not stay in memory, or a restart would silently change them");

        repairSaves();
        plugin.getConfig().set("hide-recipient-name", false);
        alice.performCommand("kc reveal");
        assertTrue(drain(alice).contains("Your assigned recipient"));
        assertNotNull(recipientOf(alice));
    }

    @Test
    void submitKeepsTheItemWhenPairingCannotBeSaved() {
        joinAll(Phase.REVEAL, alice, bob);
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND, 3));
        breakSaves();

        alice.performCommand("kc submit");

        assertTrue(drain(alice).contains(SAVE_ERROR));
        assertEquals(new ItemStack(Material.DIAMOND, 3), alice.getInventory().getItemInMainHand());
        assertFalse(plugin.getParticipantManager().hasAssignments());
    }
}
