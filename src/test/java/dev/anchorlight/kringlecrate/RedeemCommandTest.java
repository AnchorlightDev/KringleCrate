package dev.anchorlight.kringlecrate;

import dev.anchorlight.kringlecrate.utils.GiftManager;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedeemCommandTest extends KringleTestBase {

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
    void redeemDeliversEveryGiftOnce() {
        bob.performCommand("kc redeem all");
        assertTrue(drain(bob).contains("All your gifts have been redeemed"));
        assertEquals(2, count(Material.DIAMOND));
        assertEquals(1, count(Material.CAKE));
        assertEquals(0, pending());

        bob.performCommand("kc redeem all");
        assertTrue(drain(bob).contains("no valid gifts"));
        assertEquals(2, count(Material.DIAMOND), "second redeem gives nothing more");
    }

    @Test
    void redeemAllListsEachGiftWithItsSender() {
        plugin.getConfig().set("reveal-senders", true);
        bob.performCommand("kc redeem all");
        String said = drain(bob);
        assertTrue(said.contains("2x diamond from Alice"), said);
        assertTrue(said.contains("cake from Carol"), said);
    }

    @Test
    void sendersAreHiddenWhenTheSettingIsMissing() {
        plugin.getConfig().set("reveal-senders", null);
        bob.performCommand("kc redeem all");
        String said = drain(bob);
        assertTrue(said.contains("2x diamond"), said);
        assertFalse(said.contains("Alice"), said);
        assertFalse(said.contains("Carol"), said);
    }

    @Test
    void crateMenuOffFallsBackToRedeemAll() {
        plugin.getConfig().set("crate-menu", false);
        bob.performCommand("kc redeem");
        assertEquals(2, count(Material.DIAMOND));
        assertEquals(0, pending());
    }

    @Test
    void redeemIsLockedOutsideTheWindow() {
        phase(Phase.REVEAL);
        bob.performCommand("kc redeem all");
        assertTrue(drain(bob).contains("can only be redeemed during the redemption period"));
        assertEquals(2, pending());

        phase(Phase.ENDED);
        bob.performCommand("kc redeem all");
        assertEquals(0, count(Material.DIAMOND));
    }

    @Test
    void fullInventoryKeepsTheGiftsPending() {
        for (int slot = 0; slot < 36; slot++) {
            bob.getInventory().setItem(slot, new ItemStack(Material.STONE, 64));
        }
        bob.performCommand("kc redeem all");
        assertTrue(drain(bob).contains("enough inventory space"));
        assertEquals(2, pending());
    }

    @Test
    void currencyGiftsArePaidWithTheEconomyFormat() {
        FakeEconomy economy = attachEconomy();
        assertTrue(gifts.saveCurrencyGift(bob.getUniqueId().toString(), "Alice", 12.5));

        bob.performCommand("kc redeem all");

        String said = drain(bob);
        assertTrue(said.contains("totalling 12.50 coins"), said);
        assertEquals(12.5, economy.balance(bob));
        assertEquals(2, count(Material.DIAMOND));
        assertEquals(0, pending());
    }

    @Test
    void failedDepositHandsOutNothingAndKeepsEveryGift() {
        FakeEconomy economy = attachEconomy();
        economy.failDeposits = true;
        assertTrue(gifts.saveCurrencyGift(bob.getUniqueId().toString(), "Alice", 10));

        bob.performCommand("kc redeem all");

        assertTrue(drain(bob).contains("error occurred while redeeming your currency"));
        assertEquals(0, count(Material.DIAMOND));
        assertEquals(3, pending(), "items and currency all restored for a retry");

        economy.failDeposits = false;
        bob.performCommand("kc redeem all");
        assertEquals(10, economy.balance(bob));
        assertEquals(2, count(Material.DIAMOND));
    }

    @Test
    void currencyWithoutAnEconomyIsHeldBack() {
        assertTrue(gifts.saveCurrencyGift(bob.getUniqueId().toString(), "Alice", 10));
        bob.performCommand("kc redeem all");
        assertTrue(drain(bob).contains("Currency gifts are unavailable"));
        assertEquals(0, count(Material.DIAMOND));
        assertEquals(3, pending());
    }

    /**
     * Regression: gifts were handed out first and cleared after, so a failed save left them on disk
     * and they could be redeemed a second time after a restart.
     */
    @Test
    void failedSaveHandsOutNothing() {
        breakSaves();

        bob.performCommand("kc redeem all");

        assertTrue(drain(bob).contains("error occurred while redeeming your gifts"));
        assertEquals(0, count(Material.DIAMOND));
        assertEquals(2, pending());

        repairSaves();
        bob.performCommand("kc redeem all");
        assertEquals(2, count(Material.DIAMOND));
        assertEquals(0, pending());
    }

    /** Regression: a gift that could not be read back was silently deleted along with the rest. */
    @Test
    void unreadableGiftsAreKeptForRecovery() {
        String path = "gifts." + bob.getUniqueId();
        List<Object> stored = new ArrayList<>(plugin.getGiftStore().raw().getList(path));
        stored.add(Map.of("type", "ITEM", "item", "not a real item", "sender", "Mallory"));
        stored.add("garbage line");
        plugin.getGiftStore().set(path, stored);

        bob.performCommand("kc redeem all");

        assertTrue(drain(bob).contains("All your gifts have been redeemed"));
        assertEquals(2, count(Material.DIAMOND));
        List<?> left = plugin.getGiftStore().raw().getList(path);
        assertEquals(2, left.size(), "both unreadable entries stay in gifts.yml");
        assertFalse(left.toString().contains("Carol"), "readable gifts were cleared");
    }
}
