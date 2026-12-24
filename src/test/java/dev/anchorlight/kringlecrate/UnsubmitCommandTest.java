package dev.anchorlight.kringlecrate;

import dev.anchorlight.kringlecrate.utils.GiftManager.GiftRecord;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class UnsubmitCommandTest extends KringleTestBase {

    private PlayerMock alice;
    private PlayerMock bob;

    @BeforeEach
    void twoPlayers() {
        alice = server.addPlayer("Alice");
        bob = server.addPlayer("Bob");
    }

    private List<GiftRecord> giftsFor(PlayerMock player) {
        return plugin.getGiftManager().getGiftRecords(player.getUniqueId());
    }

    private void submitDiamonds() {
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND, 3));
        alice.performCommand("kc submit");
        drain(alice);
    }

    @Test
    void unsubmitReturnsTheItemToInventory() {
        joinAll(Phase.REVEAL, alice, bob);
        submitDiamonds();

        alice.performCommand("kc unsubmit");

        assertTrue(drain(alice).contains("Your gift was returned"));
        assertTrue(alice.getInventory().contains(Material.DIAMOND, 3));
        UUID recipient = recipientOf(alice);
        assertTrue(plugin.getGiftManager().getGiftRecords(recipient).isEmpty());
    }

    @Test
    void unsubmitRemovesSenderFromGiversWhenNoGiftsRemain() {
        joinAll(Phase.REVEAL, alice, bob);
        submitDiamonds();
        assertTrue(plugin.getGiftManager().hasGiven(alice.getUniqueId()));

        alice.performCommand("kc unsubmit");
        drain(alice);

        assertFalse(plugin.getGiftManager().hasGiven(alice.getUniqueId()));
    }

    @Test
    void unsubmitKeepsSenderInGiversWhenOtherGiftsRemain() {
        joinAll(Phase.REVEAL, alice, bob);
        submitDiamonds();
        alice.getInventory().setItemInMainHand(new ItemStack(Material.GOLD_INGOT, 1));
        alice.performCommand("kc submit");
        drain(alice);

        alice.performCommand("kc unsubmit");
        drain(alice);

        assertTrue(plugin.getGiftManager().hasGiven(alice.getUniqueId()));
        UUID recipient = recipientOf(alice);
        assertEquals(1, giftsFor(online(recipient)).size());
    }

    @Test
    void unsubmitTakesBackTheMostRecentGift() {
        joinAll(Phase.REVEAL, alice, bob);
        submitDiamonds();
        alice.getInventory().setItemInMainHand(new ItemStack(Material.GOLD_INGOT, 5));
        alice.performCommand("kc submit");
        drain(alice);

        alice.performCommand("kc unsubmit");

        assertTrue(drain(alice).contains("Your gift was returned"));
        assertTrue(alice.getInventory().contains(Material.GOLD_INGOT, 5));
        UUID recipient = recipientOf(alice);
        List<GiftRecord> remaining = giftsFor(online(recipient));
        assertEquals(1, remaining.size());
        assertEquals(new ItemStack(Material.DIAMOND, 3), remaining.get(0).getItem());
    }

    @Test
    void unsubmitRefundsCurrencyGift() {
        FakeEconomy economy = attachEconomy();
        economy.set(alice, 100);
        joinAll(Phase.REVEAL, alice, bob);
        alice.performCommand("kc submit currency 25");
        drain(alice);
        assertEquals(75, economy.balance(alice));

        alice.performCommand("kc unsubmit");

        assertTrue(drain(alice).contains("Your gift was returned"));
        assertEquals(100, economy.balance(alice));
    }

    @Test
    void unsubmitWithNoGiftsTellsThePlayer() {
        joinAll(Phase.REVEAL, alice, bob);
        recipientOf(alice);

        alice.performCommand("kc unsubmit");

        assertTrue(drain(alice).contains("no submitted gifts to take back"));
    }

    @Test
    void unsubmitIsBlockedBeforeRevealDate() {
        joinAll(Phase.SIGNUP, alice, bob);

        alice.performCommand("kc unsubmit");

        assertTrue(drain(alice).contains("cannot take back gifts before the reveal date"));
    }

    @Test
    void unsubmitCurrencyRestoresGiftWhenDepositFails() {
        FakeEconomy economy = attachEconomy();
        economy.set(alice, 100);
        joinAll(Phase.REVEAL, alice, bob);
        alice.performCommand("kc submit currency 25");
        drain(alice);
        assertEquals(75, economy.balance(alice));

        economy.failDeposits = true;
        alice.performCommand("kc unsubmit");

        String output = drain(alice);
        assertFalse(output.contains("Your gift was returned"));
        assertEquals(75, economy.balance(alice));
        UUID recipient = recipientOf(alice);
        assertEquals(1, plugin.getGiftManager().getGiftRecords(recipient).size());
    }

    @Test
    void unsubmitIsBlockedDuringRedemption() {
        joinAll(Phase.REVEAL, alice, bob);
        submitDiamonds();
        phase(Phase.REDEMPTION);

        alice.performCommand("kc unsubmit");

        assertTrue(drain(alice).contains("cannot take back gifts once the redemption period has started"));
        assertFalse(plugin.getGiftManager().getGiftRecords(recipientOf(alice)).isEmpty());
    }
}
