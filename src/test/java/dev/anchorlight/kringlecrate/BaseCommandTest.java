package dev.anchorlight.kringlecrate;

import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BaseCommandTest extends KringleTestBase {

    private PlayerMock alice;
    private PlayerMock bob;

    @BeforeEach
    void twoPlayers() {
        alice = server.addPlayer("Alice");
        bob = server.addPlayer("Bob");
    }

    private String run(PlayerMock player, String command) {
        drain(player);
        player.performCommand(command);
        return drain(player);
    }

    private String baseOf(PlayerMock player) {
        return plugin.getBaseManager().getBase(player.getUniqueId());
    }

    @Test
    void hereSavesWhereThePlayerIsStanding() {
        joinAll(Phase.SIGNUP, alice);
        alice.setLocation(new Location(alice.getWorld(), 100.7, 64, -200.2));
        assertTrue(run(alice, "kc base here").contains("Base location saved"));
        assertEquals("100 64 -201 in " + alice.getWorld().getName(), baseOf(alice));
    }

    @Test
    void hereMustSeeTheSky() {
        joinAll(Phase.SIGNUP, alice);
        Location at = new Location(alice.getWorld(), 100, 64, 100);
        alice.setLocation(at);
        at.clone().add(0, 5, 0).getBlock().setType(org.bukkit.Material.GLASS);
        assertTrue(run(alice, "kc base here").contains("must be able to see the sky"));
        assertNull(baseOf(alice));
    }

    @Test
    void describingABaseForgetsTheLandingSpot() {
        joinAll(Phase.SIGNUP, alice);
        alice.setLocation(new Location(alice.getWorld(), 100, 64, 100));
        run(alice, "kc base here");
        assertEquals(new Location(alice.getWorld(), 100, 64, 100),
                plugin.getBaseManager().getSpot(alice.getUniqueId()));
        run(alice, "kc base set by the lake");
        assertNull(plugin.getBaseManager().getSpot(alice.getUniqueId()));
    }

    @Test
    void setShowAndClear() {
        joinAll(Phase.SIGNUP, alice);
        assertTrue(run(alice, "kc base").contains("have not shared a base location"));
        run(alice, "kc base set 10 70 10, blue roof");
        assertTrue(run(alice, "kc base").contains("10 70 10, blue roof"));
        assertTrue(run(alice, "kc base clear").contains("has been removed"));
        assertNull(baseOf(alice));
    }

    @Test
    void badInputShowsUsage() {
        joinAll(Phase.SIGNUP, alice);
        assertTrue(run(alice, "kc base set").contains("Usage: /kc base"));
        assertTrue(run(alice, "kc base nowhere").contains("Usage: /kc base"));
        assertNull(baseOf(alice));
    }

    @Test
    void onlyParticipantsCanShareABase() {
        assertTrue(run(alice, "kc base here").contains("must join"));
        assertNull(baseOf(alice));
    }

    @Test
    void santaSeesTheRecipientsBase() {
        joinAll(Phase.SIGNUP, alice, bob);
        run(bob, "kc base set 1 2 3");
        phase(Phase.REVEAL);
        assertTrue(run(alice, "kc reveal").contains("Base location for Bob: 1 2 3"));
        assertTrue(run(alice, "kc reveal wishlist").contains("Base location for Bob: 1 2 3"));
        assertFalse(run(bob, "kc reveal").contains("Base location"), "Alice shared nothing");
    }

    @Test
    void adminsSeeABaseButOtherPlayersCannot() {
        joinAll(Phase.SIGNUP, bob);
        run(bob, "kc base set 1 2 3");
        assertFalse(run(alice, "kc wishlist view Bob").contains("1 2 3"));
        alice.setOp(true);
        assertTrue(run(alice, "kc wishlist view Bob").contains("Base location for Bob: 1 2 3"));
    }

    @Test
    void leavingRemovesTheBase() {
        joinAll(Phase.SIGNUP, alice);
        run(alice, "kc base set 1 2 3");
        run(alice, "kc leave");
        assertNull(baseOf(alice));
    }

    @Test
    void failedSaveKeepsTheOldBase() {
        joinAll(Phase.SIGNUP, alice);
        run(alice, "kc base set 1 2 3");
        breakSaves();
        assertTrue(run(alice, "kc base set 4 5 6").contains("could not be saved"));
        assertEquals("1 2 3", baseOf(alice));
        assertTrue(run(alice, "kc base clear").contains("could not be saved"));
        assertEquals("1 2 3", baseOf(alice));
    }

    /** Servers upgrading keep their messages.yml, which lacks the messages added since. */
    @Test
    void messagesMissingFromAnOlderFileStillWork() throws Exception {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        YamlConfiguration old = YamlConfiguration.loadConfiguration(file);
        old.set("base", null);
        old.set("join.base-hint", null);
        old.save(file);
        server.dispatchCommand(server.getConsoleSender(), "kc reload");
        assertTrue(run(alice, "kc join").contains("Share your base with"));
        assertTrue(run(alice, "kc base set 1 2 3").contains("Base location saved"));
    }
}
