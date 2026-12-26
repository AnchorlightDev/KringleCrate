package dev.anchorlight.kringlecrate;

import dev.anchorlight.kringlecrate.utils.GiftManager.GiftRecord;
import dev.anchorlight.kringlecrate.utils.GiftManager.GiftType;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubmitCommandTest extends KringleTestBase {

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

    private void holdDiamonds() {
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND, 3));
    }

    // --------------------------------------------------------------- items

    @Test
    void itemSubmissionStoresTheGiftAndEmptiesTheHand() {
        joinAll(Phase.REVEAL, alice, bob);
        holdDiamonds();

        alice.performCommand("kc submit");

        assertTrue(drain(alice).contains("Your gift has been submitted"));
        assertTrue(alice.getInventory().getItemInMainHand().getType().isAir());
        UUID recipient = recipientOf(alice);
        List<GiftRecord> gifts = plugin.getGiftManager().getGiftRecords(recipient);
        assertEquals(1, gifts.size());
        assertEquals(new ItemStack(Material.DIAMOND, 3), gifts.get(0).getItem());
        assertEquals("Alice", gifts.get(0).getSender());
    }

    @Test
    void submissionGeneratesAssignmentsWithoutAPriorReveal() {
        joinAll(Phase.REVEAL, alice, bob);
        holdDiamonds();
        alice.performCommand("kc submit");
        assertEquals(1, giftsFor(bob).size());
    }

    @Test
    void emptyHandIsRefused() {
        joinAll(Phase.REVEAL, alice, bob);
        alice.performCommand("kc submit");
        assertTrue(drain(alice).contains("need to hold an item"));
        assertTrue(giftsFor(bob).isEmpty());
    }

    @Test
    void submissionIsLockedBeforeTheRevealDate() {
        joinAll(Phase.SIGNUP, alice, bob);
        holdDiamonds();
        alice.performCommand("kc submit");
        assertTrue(drain(alice).contains("cannot submit gifts before the reveal date"));
        assertEquals(Material.DIAMOND, alice.getInventory().getItemInMainHand().getType());
    }

    @Test
    void submissionIsClosedDuringRedemption() {
        joinAll(Phase.REDEMPTION, alice, bob);
        plugin.getConfig().set("late-gifts", false);
        holdDiamonds();
        alice.performCommand("kc submit");
        assertTrue(drain(alice).contains("Gift submissions are closed"));
        assertEquals(Material.DIAMOND, alice.getInventory().getItemInMainHand().getType());
    }

    /** Regression: after redemption-end, submission reopened and the gift could never be redeemed. */
    @Test
    void submissionStaysClosedAfterRedemptionEnds() {
        joinAll(Phase.ENDED, alice, bob);
        holdDiamonds();
        alice.performCommand("kc submit");
        assertTrue(drain(alice).contains("Gift submissions are closed"));
        assertEquals(Material.DIAMOND, alice.getInventory().getItemInMainHand().getType());
        assertTrue(giftsFor(bob).isEmpty());
    }

    @Test
    void nonParticipantHasNoRecipient() {
        joinAll(Phase.REVEAL, alice, bob);
        PlayerMock outsider = server.addPlayer("Outsider");
        outsider.getInventory().setItemInMainHand(new ItemStack(Material.DIRT));
        outsider.performCommand("kc submit");
        assertTrue(drain(outsider).contains("do not have an assigned recipient"));
        assertEquals(Material.DIRT, outsider.getInventory().getItemInMainHand().getType());
    }

    /** Regression: a failed save was never detected, so the item was taken and the gift lost on restart. */
    @Test
    void failedSaveKeepsTheItemInHand() {
        joinAll(Phase.REVEAL, alice, bob);
        recipientOf(alice); // assignments must exist before saves break
        holdDiamonds();
        breakSaves();

        alice.performCommand("kc submit");

        assertTrue(drain(alice).contains("error occurred while submitting"));
        assertEquals(new ItemStack(Material.DIAMOND, 3), alice.getInventory().getItemInMainHand());
        assertTrue(giftsFor(bob).isEmpty(), "the unsaved gift must be rolled back in memory too");
    }

    /** Regression: a non-UUID pairing reached UUID.fromString in GiftManager and threw. */
    @Test
    void damagedPairingRefusesTheGiftAndKeepsTheItem() {
        joinAll(Phase.REVEAL, alice, bob);
        plugin.getParticipantManager().ensureAssignments();
        plugin.getGiftStore().set("assignments." + alice.getUniqueId(), "not-a-uuid");
        holdDiamonds();

        alice.performCommand("kc submit");

        assertTrue(drain(alice).contains("do not have an assigned recipient"));
        assertEquals(new ItemStack(Material.DIAMOND, 3), alice.getInventory().getItemInMainHand());
    }

    // ------------------------------------------------------------ currency

    @Test
    void currencyGiftMovesMoneyIntoAPendingGift() {
        FakeEconomy economy = attachEconomy();
        economy.set(alice, 100);
        joinAll(Phase.REVEAL, alice, bob);

        alice.performCommand("kc submit currency 25");

        assertTrue(drain(alice).contains("You have gifted 25.00 coins"), "uses the economy's own formatting");
        assertEquals(75, economy.balance(alice));
        List<GiftRecord> gifts = giftsFor(bob);
        assertEquals(1, gifts.size());
        assertEquals(GiftType.CURRENCY, gifts.get(0).getType());
        assertEquals(25, gifts.get(0).getCurrencyAmount());
    }

    /** Regression: the refund sat in a catch block that a failed save never reached, so money vanished. */
    @Test
    void failedCurrencySaveRefundsTheSender() {
        FakeEconomy economy = attachEconomy();
        economy.set(alice, 100);
        joinAll(Phase.REVEAL, alice, bob);
        recipientOf(alice);
        breakSaves();

        alice.performCommand("kc submit currency 25");

        assertTrue(drain(alice).contains("error occurred while submitting"));
        assertEquals(100, economy.balance(alice));
        assertTrue(giftsFor(bob).isEmpty());
    }

    @Test
    void currencyAmountsAreValidated() {
        FakeEconomy economy = attachEconomy();
        economy.set(alice, 10);
        joinAll(Phase.REVEAL, alice, bob);

        alice.performCommand("kc submit currency");
        assertTrue(drain(alice).contains("Usage: /kc submit currency"));
        alice.performCommand("kc submit currency lots");
        assertTrue(drain(alice).contains("Invalid amount"));
        alice.performCommand("kc submit currency NaN");
        assertTrue(drain(alice).contains("Invalid amount"));
        alice.performCommand("kc submit currency Infinity");
        assertTrue(drain(alice).contains("Invalid amount"));
        alice.performCommand("kc submit currency -5");
        assertTrue(drain(alice).contains("greater than zero"));
        alice.performCommand("kc submit currency 50");
        assertTrue(drain(alice).contains("do not have enough funds"));

        assertEquals(10, economy.balance(alice));
        assertTrue(giftsFor(bob).isEmpty());
    }

    @Test
    void currencyWithoutAnEconomyIsUnavailable() {
        joinAll(Phase.REVEAL, alice, bob);
        alice.performCommand("kc submit currency 5");
        assertTrue(drain(alice).contains("Currency gifts are currently unavailable"));
    }
}
