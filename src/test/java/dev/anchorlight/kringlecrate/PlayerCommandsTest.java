package dev.anchorlight.kringlecrate;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** /kc join, /kc reveal and /kc wishlist. */
class PlayerCommandsTest extends KringleTestBase {

    // ---------------------------------------------------------------- join

    @Test
    void joinDuringSignUpAddsTheParticipant() {
        PlayerMock alice = server.addPlayer("Alice");
        alice.performCommand("kc join");
        assertTrue(drain(alice).contains("successfully joined"));
        assertTrue(plugin.getParticipantManager().getParticipants().contains(alice.getUniqueId().toString()));
    }

    @Test
    void joiningTwiceIsRefused() {
        PlayerMock alice = server.addPlayer("Alice");
        alice.performCommand("kc join");
        drain(alice);
        alice.performCommand("kc join");
        assertTrue(drain(alice).contains("already joined"));
        assertEquals(1, plugin.getParticipantManager().getParticipants().size());
    }

    @Test
    void joinClosesAtTheRevealDate() {
        phase(Phase.REVEAL);
        PlayerMock late = server.addPlayer("Late");
        late.performCommand("kc join");
        assertTrue(drain(late).contains("Sign-ups have closed"));
        assertTrue(plugin.getParticipantManager().getParticipants().isEmpty());
    }

    @Test
    void adminCanJoinAfterTheRevealDate() {
        phase(Phase.REVEAL);
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        admin.performCommand("kc join");
        assertTrue(drain(admin).contains("successfully joined"));
    }

    // -------------------------------------------------------------- reveal

    @Test
    void revealIsLockedBeforeTheRevealDate() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.SIGNUP, alice, bob);
        alice.performCommand("kc reveal");
        assertTrue(drain(alice).contains("cannot reveal your recipient until"));
        assertFalse(plugin.getGiftStore().contains("assignments"));
    }

    @Test
    void revealShowsTheAssignedRecipient() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        plugin.getConfig().set("hide-recipient-name", false);
        alice.performCommand("kc reveal");
        assertTrue(drain(alice).contains("Your assigned recipient is: Bob"));
    }

    @Test
    void revealHidesRecipientNameByDefault() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        alice.performCommand("kc reveal");
        String output = drain(alice);
        assertTrue(output.contains("Your recipient has been assigned"), output);
        assertTrue(output.contains("Hover to see"), output);
    }

    @Test
    void revealRefusesNonParticipants() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        PlayerMock outsider = server.addPlayer("Outsider");
        joinAll(Phase.REVEAL, alice, bob);
        outsider.performCommand("kc reveal");
        assertTrue(drain(outsider).contains("not part of the Secret Santa"));
    }

    @Test
    void revealNeedsAtLeastTwoParticipants() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.REVEAL, alice);
        alice.performCommand("kc reveal");
        assertTrue(drain(alice).contains("Not enough participants"));
    }

    @Test
    void revealWishlistShowsOnlyTheRecipientsList() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.SIGNUP, alice, bob);
        bob.performCommand("kc wishlist add a red scarf");
        alice.performCommand("kc wishlist add a secret thing");
        drain(alice);
        drain(bob);
        phase(Phase.REVEAL);

        alice.performCommand("kc reveal");
        drain(alice);
        alice.performCommand("kc reveal wishlist");
        String shown = drain(alice);
        assertTrue(shown.contains("Wishlist for Bob"));
        assertTrue(shown.contains("a red scarf"));
        assertFalse(shown.contains("a secret thing"), "must not show anyone else's list");
    }

    @Test
    void revealWishlistBeforeAssignmentAsksToRevealFirst() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        alice.performCommand("kc reveal wishlist");
        assertTrue(drain(alice).contains("must reveal your recipient"));
    }

    @Test
    void revealLockMessageSaysNotScheduledWhenTheConfigIsBroken() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.SIGNUP, alice);
        plugin.getConfig().set("reveal-date", "next tuesday");
        alice.performCommand("kc reveal");
        assertTrue(drain(alice).contains("until the reveal day: not scheduled yet"));
    }

    /** Regression: a non-UUID pairing in gifts.yml made UUID.fromString throw inside /kc reveal. */
    @Test
    void damagedPairingIsReportedInsteadOfThrowing() {
        PlayerMock alice = server.addPlayer("Alice");
        PlayerMock bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        plugin.getParticipantManager().ensureAssignments();
        plugin.getGiftStore().set("assignments." + alice.getUniqueId(), "Bob");

        alice.performCommand("kc reveal");
        assertTrue(drain(alice).contains("No recipient assigned"));

        alice.performCommand("kc reveal wishlist");
        assertTrue(drain(alice).contains("No recipient assigned"), "not the misleading 'reveal first'");

        plugin.getConfig().set("hide-recipient-name", false);
        bob.performCommand("kc reveal");
        assertTrue(drain(bob).contains("Your assigned recipient is: Alice"), "other pairings still work");
    }

    // ------------------------------------------------------------ wishlist

    @Test
    void wishlistNeedsTheEventJoined() {
        PlayerMock alice = server.addPlayer("Alice");
        alice.performCommand("kc wishlist add cake");
        assertTrue(drain(alice).contains("must join"));
        assertTrue(plugin.getWishlistManager().getWishlist(alice.getUniqueId()).isEmpty());
    }

    @Test
    void wishlistAddViewRemove() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.SIGNUP, alice);
        UUID id = alice.getUniqueId();

        alice.performCommand("kc wishlist add diamond pickaxe");
        assertTrue(drain(alice).contains("Added to your wishlist: diamond pickaxe"));
        alice.performCommand("kc wishlist add Diamond Pickaxe");
        assertTrue(drain(alice).contains("already exists"));

        alice.performCommand("kc wishlist");
        assertTrue(drain(alice).contains("diamond pickaxe"));

        alice.performCommand("kc wishlist remove DIAMOND PICKAXE");
        assertTrue(drain(alice).contains("Removed from your wishlist"));
        assertEquals(List.of(), plugin.getWishlistManager().getWishlist(id));

        alice.performCommand("kc wishlist remove nothing");
        assertTrue(drain(alice).contains("No wishlist entry matched"));
    }

    @Test
    void wishlistEntriesCannotInjectFormatting() {
        PlayerMock alice = server.addPlayer("Alice");
        joinAll(Phase.SIGNUP, alice);
        alice.performCommand("kc wishlist add <click:run_command:/op Alice>free stuff");
        // Placeholders are inserted as plain text, so the tag shows literally instead of running.
        assertTrue(drain(alice).contains("<click:run_command:/op Alice>free stuff"));
    }
}
