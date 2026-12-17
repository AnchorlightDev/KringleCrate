package dev.anchorlight.kringlecrate;

import dev.anchorlight.kringlecrate.utils.ParticipantManager;
import dev.anchorlight.kringlecrate.utils.WishlistManager;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManagersTest extends KringleTestBase {

    @Test
    void assignmentsFormOneLoopWithNoSelfPairs() {
        ParticipantManager participants = plugin.getParticipantManager();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 7; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id.toString());
            participants.addParticipant(id);
        }

        participants.ensureAssignments();

        Map<String, String> pairs = new HashMap<>();
        for (String giver : ids) {
            String recipient = participants.getAssignedPlayer(giver);
            assertTrue(ids.contains(recipient), "recipient must be a participant");
            assertNotEquals(giver, recipient, "nobody buys for themselves");
            pairs.put(giver, recipient);
        }
        assertEquals(ids, new HashSet<>(pairs.values()), "everyone receives exactly once");

        // Following the chain from anyone visits everyone: a single loop, no closed sub-groups.
        String start = ids.iterator().next();
        String cursor = start;
        int steps = 0;
        do {
            cursor = pairs.get(cursor);
            steps++;
        } while (!cursor.equals(start));
        assertEquals(ids.size(), steps);
    }

    @Test
    void ensureAssignmentsNeverReshuffles() {
        ParticipantManager participants = plugin.getParticipantManager();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        participants.addParticipant(a);
        participants.addParticipant(b);
        participants.addParticipant(c);
        participants.ensureAssignments();
        String first = participants.getAssignedPlayer(a.toString());

        for (int i = 0; i < 20; i++) {
            participants.ensureAssignments();
        }
        assertEquals(first, participants.getAssignedPlayer(a.toString()));
    }

    @Test
    void singleParticipantGetsNoAssignment() {
        ParticipantManager participants = plugin.getParticipantManager();
        UUID solo = UUID.randomUUID();
        participants.addParticipant(solo);
        participants.ensureAssignments();
        assertNull(participants.getAssignedPlayer(solo.toString()));
        assertFalse(plugin.getGiftStore().contains("assignments"),
                "no assignments section, so a later join can still be paired");
    }

    @Test
    void addingAParticipantTwiceKeepsOneEntry() {
        UUID id = UUID.randomUUID();
        plugin.getParticipantManager().addParticipant(id);
        plugin.getParticipantManager().addParticipant(id);
        assertEquals(List.of(id.toString()), plugin.getParticipantManager().getParticipants());
    }

    @Test
    void wishlistRejectsBlankAndCaseInsensitiveDuplicates() {
        WishlistManager wishlists = plugin.getWishlistManager();
        UUID id = UUID.randomUUID();
        assertEquals(WishlistManager.Edit.CHANGED, wishlists.addItem(id, "  Diamond Pickaxe "));
        assertEquals(WishlistManager.Edit.UNCHANGED, wishlists.addItem(id, "diamond pickaxe"));
        assertEquals(WishlistManager.Edit.UNCHANGED, wishlists.addItem(id, "   "));
        assertEquals(List.of("Diamond Pickaxe"), wishlists.getWishlist(id));
    }

    @Test
    void wishlistRemoveIsCaseInsensitiveAndReportsMisses() {
        WishlistManager wishlists = plugin.getWishlistManager();
        UUID id = UUID.randomUUID();
        wishlists.addItem(id, "Cake");
        assertEquals(WishlistManager.Edit.UNCHANGED, wishlists.removeItem(id, "pie"));
        assertEquals(WishlistManager.Edit.CHANGED, wishlists.removeItem(id, "CAKE"));
        assertTrue(wishlists.getWishlist(id).isEmpty());
        assertEquals(WishlistManager.Edit.UNCHANGED, wishlists.removeItem(id, "cake"), "empty list removes nothing");
    }
}
