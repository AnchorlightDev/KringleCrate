package dev.anchorlight.kringlecrate;

import dev.anchorlight.kringlecrate.listeners.CrateMenu;
import dev.anchorlight.kringlecrate.utils.GiftManager;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrateMenuTest extends KringleTestBase {

    private PlayerMock bob;
    private GiftManager gifts;

    @BeforeEach
    void recipientWithGifts() {
        bob = server.addPlayer("Bob");
        gifts = plugin.getGiftManager();
        String id = bob.getUniqueId().toString();
        assertTrue(gifts.saveGiftSubmission(id, "Alice", new ItemStack(Material.DIAMOND, 2)));
        assertTrue(gifts.saveGiftSubmission(id, "Carol", new ItemStack(Material.CAKE)));
        phase(Phase.REDEMPTION);
    }

    private CrateMenu.Crate openCrate() {
        bob.performCommand("kc redeem");
        CrateMenu.Crate crate = CrateMenu.openCrate(bob);
        assertNotNull(crate, "/kc redeem should open the crate");
        return crate;
    }

    private InventoryClickEvent click(int slot) {
        return bob.simulateInventoryClick(bob.getOpenInventory(), ClickType.LEFT, slot);
    }

    private String nameAt(CrateMenu.Crate crate, int slot) {
        ItemStack item = crate.getInventory().getItem(slot);
        return item == null ? null : PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
    }

    private int count(Material material) {
        int total = 0;
        for (ItemStack item : bob.getInventory().getStorageContents()) {
            if (item != null && item.getType() == material) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private int pending() {
        return gifts.getGiftRecords(bob.getUniqueId()).size();
    }

    @Test
    void crateShowsOneWrappedPresentPerGift() {
        plugin.getConfig().set("reveal-senders", true);
        CrateMenu.Crate crate = openCrate();
        assertEquals(2, crate.remaining());
        assertEquals(9, crate.getInventory().getSize());
        assertEquals(Material.RED_SHULKER_BOX, crate.getInventory().getItem(0).getType());
        assertEquals("A gift from Alice", nameAt(crate, 0));
        assertEquals("A gift from Carol", nameAt(crate, 1));
        assertEquals(0, count(Material.DIAMOND), "opening the crate hands nothing out");
        assertEquals(2, pending());
    }

    @Test
    void sendersAreHiddenByDefaultOnPresentsAndUnwrapping() {
        CrateMenu.Crate crate = openCrate();
        assertEquals("A wrapped gift", nameAt(crate, 0));
        click(0);
        String said = drain(bob);
        assertTrue(said.contains("You unwrapped 2x diamond!"), said);
        assertFalse(said.contains("Alice"));
    }

    @Test
    void clickingAPresentUnwrapsExactlyThatGift() {
        plugin.getConfig().set("reveal-senders", true);
        CrateMenu.Crate crate = openCrate();
        drain(bob);

        InventoryClickEvent event = click(0);

        assertTrue(event.isCancelled(), "the present itself must never be picked up");
        assertTrue(drain(bob).contains("You unwrapped 2x diamond from Alice!"));
        assertEquals(2, count(Material.DIAMOND));
        assertEquals(0, count(Material.CAKE));
        assertNull(crate.getInventory().getItem(0));
        assertEquals(1, crate.remaining());
        assertEquals(1, pending(), "removed from storage as it is opened");
        assertEquals("Carol", gifts.getGiftRecords(bob.getUniqueId()).get(0).getSender());
    }

    @Test
    void presentsCannotBeTakenOrSwappedOut() {
        CrateMenu.Crate crate = openCrate();
        for (ClickType type : new ClickType[]{ClickType.SHIFT_LEFT, ClickType.NUMBER_KEY, ClickType.RIGHT}) {
            InventoryClickEvent event = bob.simulateInventoryClick(bob.getOpenInventory(), type, 20);
            assertTrue(event.isCancelled(), type + " in the player's own inventory must be cancelled");
        }
        assertEquals(2, crate.remaining());
        assertEquals(0, count(Material.RED_SHULKER_BOX), "no wrapped present ever reaches the player");
        assertEquals(2, pending());
    }

    @Test
    void clickingAnEmptySlotDoesNothing() {
        CrateMenu.Crate crate = openCrate();
        click(5);
        assertEquals(2, crate.remaining());
        assertEquals(2, pending());
    }

    @Test
    void openingTheLastPresentClosesTheCrate() {
        openCrate();
        click(0);
        click(1);
        server.getScheduler().performOneTick();
        assertNull(CrateMenu.openCrate(bob));
        assertTrue(drain(bob).contains("All your gifts have been redeemed"));
        assertEquals(0, pending());
    }

    @Test
    void closingTheCrateKeepsUnopenedGifts() {
        openCrate();
        click(0);
        bob.closeInventory();
        assertEquals(1, pending());
        bob.performCommand("kc redeem");
        assertEquals(1, CrateMenu.openCrate(bob).remaining());
    }

    /** The menu has its own save-before-deliver step; a failed save must hand out nothing. */
    @Test
    void failedSaveOnUnwrapHandsOutNothing() {
        CrateMenu.Crate crate = openCrate();
        drain(bob);
        breakSaves();

        click(0);

        assertTrue(drain(bob).contains("error occurred while redeeming"));
        assertEquals(0, count(Material.DIAMOND));
        assertEquals(2, crate.remaining(), "present stays in the crate for a retry");
        assertEquals(2, pending());
    }

    @Test
    void noFreeSlotKeepsThePresentWrapped() {
        CrateMenu.Crate crate = openCrate();
        for (int slot = 0; slot < 36; slot++) {
            bob.getInventory().setItem(slot, new ItemStack(Material.STONE, 64));
        }
        drain(bob);
        click(0);
        assertTrue(drain(bob).contains("Make a free inventory slot"));
        assertEquals(2, crate.remaining());
        assertEquals(2, pending());
    }

    @Test
    void currencyPresentsPayOutWithTheEconomyFormat() {
        plugin.getConfig().set("reveal-senders", true);
        FakeEconomy economy = attachEconomy();
        assertTrue(gifts.saveCurrencyGift(bob.getUniqueId().toString(), "Dave", 7.5));
        openCrate();
        drain(bob);

        click(2);

        assertTrue(drain(bob).contains("You unwrapped 7.50 coins from Dave!"));
        assertEquals(7.5, economy.balance(bob));
        assertEquals(2, pending());
    }

    @Test
    void failedDepositPutsTheCurrencyGiftBack() {
        FakeEconomy economy = attachEconomy();
        economy.failDeposits = true;
        assertTrue(gifts.saveCurrencyGift(bob.getUniqueId().toString(), "Dave", 7.5));
        CrateMenu.Crate crate = openCrate();
        drain(bob);

        click(2);

        assertTrue(drain(bob).contains("error occurred while redeeming your currency"));
        assertEquals(0, economy.balance(bob));
        assertEquals(3, pending(), "the money gift is back in storage");
        assertEquals(3, crate.remaining());
    }

    @Test
    void presentAlreadyOpenedElsewhereIsReportedNotDuplicated() {
        CrateMenu.Crate crate = openCrate();
        // Same gifts redeemed another way while this crate is still open.
        plugin.getGiftManager().clearRedeemed(bob.getUniqueId());
        drain(bob);

        click(0);

        assertTrue(drain(bob).contains("already been opened"));
        assertEquals(0, count(Material.DIAMOND));
        assertEquals(1, crate.remaining());
    }

    @Test
    void unwrappingClosesWhenRedemptionHasEnded() {
        openCrate();
        phase(Phase.ENDED);
        drain(bob);
        click(0);
        assertTrue(drain(bob).contains("can only be redeemed during the redemption period"));
        assertEquals(0, count(Material.DIAMOND));
        server.getScheduler().performOneTick();
        assertNull(CrateMenu.openCrate(bob));
    }

    @Test
    void identicalGiftsAreEachDeliveredOnce() {
        String id = bob.getUniqueId().toString();
        assertTrue(gifts.saveGiftSubmission(id, "Alice", new ItemStack(Material.DIAMOND, 2)));
        openCrate();
        click(0);
        click(2);
        assertEquals(4, count(Material.DIAMOND));
        assertEquals(1, pending(), "only Carol's cake is left");
    }

    @Test
    void moreThanOneCratefulReopensWithTheRest() {
        String id = bob.getUniqueId().toString();
        for (int i = 0; i < 53; i++) {
            assertTrue(gifts.saveGiftSubmission(id, "Elf" + i, new ItemStack(Material.STICK)));
        }
        // 55 gifts: a full 54-slot crate, plus one more.
        CrateMenu.Crate crate = openCrate();
        assertEquals(54, crate.getInventory().getSize());
        assertEquals(54, crate.remaining());

        bob.getInventory().clear();
        for (int slot = 2; slot < 54; slot++) {
            click(slot); // sticks first, so they stack into one inventory slot
        }
        click(0);
        click(1);
        server.getScheduler().performOneTick();

        CrateMenu.Crate next = CrateMenu.openCrate(bob);
        assertNotNull(next, "the remaining gift gets a fresh crate");
        assertEquals(1, next.remaining());
    }

    @Test
    void nothingToRedeemOpensNoCrate() {
        plugin.getGiftManager().clearRedeemed(bob.getUniqueId());
        bob.performCommand("kc redeem");
        assertTrue(drain(bob).contains("no valid gifts"));
        assertNull(CrateMenu.openCrate(bob));
    }
}
