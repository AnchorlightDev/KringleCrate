package dev.anchorlight.kringlecrate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

class LeaveCommandTest extends KringleTestBase {

    private PlayerMock alice;
    private PlayerMock bob;

    @BeforeEach
    void twoPlayers() {
        alice = server.addPlayer("Alice");
        bob = server.addPlayer("Bob");
    }

    @Test
    void leaveRemovesFromParticipants() {
        phase(Phase.SIGNUP);
        alice.performCommand("kc join");
        drain(alice);

        alice.performCommand("kc leave");

        assertTrue(drain(alice).contains("left the Secret Santa event"));
        assertFalse(plugin.getParticipantManager().getParticipants()
                .contains(alice.getUniqueId().toString()));
    }

    @Test
    void leaveClearsWishlist() {
        phase(Phase.SIGNUP);
        alice.performCommand("kc join");
        drain(alice);
        alice.performCommand("kc wishlist add Cake");
        drain(alice);
        assertFalse(plugin.getWishlistManager().getWishlist(alice.getUniqueId()).isEmpty());

        alice.performCommand("kc leave");
        drain(alice);

        assertTrue(plugin.getWishlistManager().getWishlist(alice.getUniqueId()).isEmpty());
    }

    @Test
    void leaveRefusedAfterAssignments() {
        joinAll(Phase.REVEAL, alice, bob);
        recipientOf(alice);

        alice.performCommand("kc leave");

        assertTrue(drain(alice).contains("cannot leave after pairings have been generated"));
        assertTrue(plugin.getParticipantManager().getParticipants()
                .contains(alice.getUniqueId().toString()));
    }

    @Test
    void leaveRefusedWhenNotJoined() {
        phase(Phase.SIGNUP);

        alice.performCommand("kc leave");

        assertTrue(drain(alice).contains("not part of the Secret Santa event"));
    }

    @Test
    void canRejoinAfterLeaving() {
        phase(Phase.SIGNUP);
        alice.performCommand("kc join");
        drain(alice);

        alice.performCommand("kc leave");
        drain(alice);

        alice.performCommand("kc join");
        assertTrue(drain(alice).contains("successfully joined"));
        assertTrue(plugin.getParticipantManager().getParticipants()
                .contains(alice.getUniqueId().toString()));
    }
}
