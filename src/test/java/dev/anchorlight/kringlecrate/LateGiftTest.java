package dev.anchorlight.kringlecrate;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A Santa who has not given may send one gift while redemption is open. */
class LateGiftTest extends KringleTestBase {

    private PlayerMock alice;
    private PlayerMock bob;

    @BeforeEach
    void pairedDuringRedemption() {
        alice = server.addPlayer("Alice");
        bob = server.addPlayer("Bob");
        joinAll(Phase.REVEAL, alice, bob);
        plugin.getParticipantManager().ensureAssignments();
        phase(Phase.REDEMPTION);
    }

    private String submit(Material material) {
        drain(alice);
        alice.getInventory().setItemInMainHand(new ItemStack(material));
        alice.performCommand("kc submit");
        return drain(alice);
    }

    private int giftsForBob() {
        return plugin.getGiftManager().getGiftRecords(bob.getUniqueId()).size();
    }

    private String rejoin(PlayerMock player) {
        drain(player);
        server.getPluginManager().callEvent(new PlayerJoinEvent(player, (Component) null));
        server.getScheduler().performTicks(40);
        return drain(player);
    }

    @Test
    void lateGiftIsAcceptedAnnouncedAndRedeemable() {
        drain(bob);
        assertTrue(submit(Material.DIAMOND).contains("Your gift has been submitted"));
        String told = drain(bob);
        assertTrue(told.contains("a late gift just arrived"), told);
        assertFalse(told.contains("Alice"), told);

        bob.performCommand("kc redeem all");
        assertTrue(bob.getInventory().contains(Material.DIAMOND));
    }

    @Test
    void onlyOneLateGiftIsAccepted() {
        submit(Material.DIAMOND);
        assertTrue(submit(Material.CAKE).contains("Gift submissions are closed"));
        assertEquals(Material.CAKE, alice.getInventory().getItemInMainHand().getType());
        assertEquals(1, giftsForBob());
    }

    @Test
    void aSantaWhoGaveOnTimeCannotSendMore() {
        phase(Phase.REVEAL);
        submit(Material.DIAMOND);
        phase(Phase.REDEMPTION);
        assertTrue(submit(Material.CAKE).contains("Gift submissions are closed"));
        assertEquals(1, giftsForBob());
    }

    @Test
    void aFailedSaveLeavesTheLateGiftOpen() {
        breakSaves();
        assertTrue(submit(Material.DIAMOND).contains("error occurred while submitting"));
        assertEquals(Material.DIAMOND, alice.getInventory().getItemInMainHand().getType());
        repairSaves();
        assertTrue(submit(Material.DIAMOND).contains("Your gift has been submitted"));
    }

    @Test
    void lateCurrencyGiftsWorkToo() {
        FakeEconomy economy = attachEconomy();
        economy.set(alice, 100);
        alice.performCommand("kc submit currency 25");
        assertEquals(75, economy.balance(alice));
        assertEquals(1, giftsForBob());
    }

    @Test
    void revealStaysOpenUntilTheLateGiftIsSent() {
        alice.performCommand("kc reveal");
        assertTrue(drain(alice).contains("Your assigned recipient is: Bob"));
        submit(Material.DIAMOND);
        alice.performCommand("kc reveal");
        assertTrue(drain(alice).contains("no longer available"));
    }

    @Test
    void loginReminderStopsOnceTheGiftIsSent() {
        assertTrue(rejoin(alice).contains("it's not too late"));
        submit(Material.DIAMOND);
        assertFalse(rejoin(alice).contains("it's not too late"));
    }

    @Test
    void closedWhenSwitchedOffOrOver() {
        plugin.getConfig().set("late-gifts", false);
        assertTrue(submit(Material.DIAMOND).contains("Gift submissions are closed"));
        assertFalse(rejoin(alice).contains("it's not too late"));
        plugin.getConfig().set("late-gifts", true);
        phase(Phase.ENDED);
        assertTrue(submit(Material.DIAMOND).contains("Gift submissions are closed"));
        assertEquals(0, giftsForBob());
    }

    @Test
    void santasAreToldWhetherTheirNameIsShown() {
        assertTrue(submit(Material.DIAMOND).contains("will not be told who it is from"));
        phase(Phase.REVEAL);
        plugin.getConfig().set("reveal-senders", true);
        assertTrue(submit(Material.CAKE).contains("will see your name"));
    }
}
