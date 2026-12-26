package dev.anchorlight.kringlecrate.listeners;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.Display;
import dev.anchorlight.kringlecrate.utils.GiftManager;
import dev.anchorlight.kringlecrate.utils.GiftManager.GiftRecord;
import dev.anchorlight.stonelib.economy.EconomyService;
import dev.anchorlight.stonelib.message.MessageService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The crate: a chest menu of wrapped presents, opened one click at a time.
 *
 * <p>Every unwrap is its own all-or-nothing step, with the same rule as {@code /kc redeem all}:
 * the gift is removed from gifts.yml and saved BEFORE it is handed over, so a failed save hands over
 * nothing, and a delivered gift can never be redeemed again after a restart. Closing the menu
 * changes nothing: unopened presents stay in storage.
 */
public class CrateMenu implements Listener {

    /** A double chest. More gifts than this are shown in a fresh crate once these are opened. */
    static final int MAX_SLOTS = 54;
    private static final int ROW = 9;

    private final KringleCrate plugin;

    public CrateMenu(KringleCrate plugin) {
        this.plugin = plugin;
    }

    /** Marks our inventories, and remembers which gift each slot holds. */
    public static final class Crate implements InventoryHolder {
        private final UUID owner;
        private final Map<Integer, GiftRecord> slots = new HashMap<>();
        private Inventory inventory;

        private Crate(UUID owner) {
            this.owner = owner;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public int remaining() {
            return slots.size();
        }
    }

    /** Opens a crate showing up to {@link #MAX_SLOTS} of {@code gifts} as wrapped presents. */
    public void open(Player player, List<GiftRecord> gifts) {
        MessageService messages = plugin.getMessages();
        int shown = Math.min(gifts.size(), MAX_SLOTS);
        // Chest menus come in whole rows of 9: round up, with at least one row.
        int size = Math.max(ROW, ((shown + ROW - 1) / ROW) * ROW);

        Crate crate = new Crate(player.getUniqueId());
        crate.inventory = Bukkit.createInventory(crate, size,
                messages.getNamedUnprefixed("crate.title", "count", String.valueOf(gifts.size())));
        for (int slot = 0; slot < shown; slot++) {
            GiftRecord gift = gifts.get(slot);
            crate.slots.put(slot, gift);
            crate.inventory.setItem(slot, wrapped(gift));
        }
        player.openInventory(crate.inventory);
    }

    private ItemStack wrapped(GiftRecord gift) {
        MessageService messages = plugin.getMessages();
        Material material = Material.matchMaterial(plugin.getConfig().getString("crate.present-item", "RED_SHULKER_BOX"));
        if (material == null || !material.isItem() || material.isAir()) {
            material = Material.RED_SHULKER_BOX;
        }
        ItemStack present = new ItemStack(material);
        ItemMeta meta = present.getItemMeta();
        Component name = plugin.revealsSenders()
                ? messages.getNamedUnprefixed("crate.present-from", "sender", gift.getSender())
                : messages.getNamedUnprefixed("crate.present");
        meta.displayName(name.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        meta.lore(List.of(messages.getNamedUnprefixed("crate.present-lore")
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)));
        present.setItemMeta(meta);
        return present;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Crate crate)) {
            return;
        }
        // Nothing moves in or out of a crate by hand: no taking presents, no shift-clicking items in.
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()
                || !(event.getWhoClicked() instanceof Player player)
                || !player.getUniqueId().equals(crate.owner)) {
            return;
        }
        GiftRecord gift = crate.slots.get(event.getSlot());
        if (gift != null) {
            unwrap(player, crate, event.getSlot(), gift);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Crate) {
            event.setCancelled(true);
        }
    }

    /**
     * Opens one present: checks it can be delivered, removes it from gifts.yml (saving), then hands
     * it over. Any failure before the removal leaves the present wrapped; a failed money deposit
     * after it puts the gift back.
     */
    void unwrap(Player player, Crate crate, int slot, GiftRecord gift) {
        MessageService messages = plugin.getMessages();
        GiftManager gifts = plugin.getGiftManager();
        UUID owner = crate.owner;

        if (!plugin.getSchedule().isInRedemptionPeriod()) {
            messages.send(player, "redeem.outside-period", plugin.getSchedule().formattedRedemptionPeriod());
            closeLater(player);
            return;
        }

        EconomyService economy = null;
        if (gift.getType() == GiftManager.GiftType.ITEM) {
            if (!hasFreeSlot(player)) {
                messages.send(player, "crate.no-space");
                return;
            }
        } else {
            economy = plugin.getEconomyService();
            if (economy == null || !economy.isAvailable()) {
                messages.send(player, "redeem.currency-unavailable");
                return;
            }
        }

        switch (gifts.take(owner, gift)) {
            case GONE -> {
                clear(crate, slot);
                messages.send(player, "crate.gone");
                finishIfEmpty(player, crate);
                return;
            }
            case SAVE_FAILED -> {
                messages.send(player, "redeem.item-error");
                return;
            }
            case TAKEN -> {
                // Removed from disk; now hand it over.
            }
        }

        String what;
        if (gift.getType() == GiftManager.GiftType.ITEM) {
            ItemStack item = gift.getItem();
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
            for (ItemStack dropped : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), dropped);
            }
            what = Display.itemWithAmount(item);
        } else {
            if (!economy.deposit(player, gift.getCurrencyAmount())) {
                gifts.giveBack(owner, gift);
                messages.send(player, "redeem.currency-error");
                return;
            }
            what = economy.format(gift.getCurrencyAmount());
        }

        clear(crate, slot);
        if (plugin.revealsSenders()) {
            messages.send(player, "crate.unwrapped-from", what, gift.getSender());
        } else {
            messages.send(player, "crate.unwrapped", what);
        }
        celebrate(player);
        plugin.getLogger().info("[REDEEM] " + player.getName() + " unwrapped " + what + " from " + gift.getSender() + ".");
        finishIfEmpty(player, crate);
    }

    /** Same rule as /kc redeem all: an empty main-inventory slot (armour and off-hand excluded). */
    private static boolean hasFreeSlot(Player player) {
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType().isAir()) {
                return true;
            }
        }
        return false;
    }

    private static Inventory topOf(Player player) {
        return player.getOpenInventory() == null ? null : player.getOpenInventory().getTopInventory();
    }

    private static void clear(Crate crate, int slot) {
        crate.slots.remove(slot);
        crate.inventory.setItem(slot, null);
    }

    private void finishIfEmpty(Player player, Crate crate) {
        if (crate.remaining() > 0) {
            return;
        }
        if (plugin.getGiftManager().getGiftRecords(crate.owner).isEmpty()) {
            plugin.getCrateDrop().remove(crate.owner);
        }
        // More than a crateful: show the rest. Otherwise we are done. Either way, change the open
        // inventory on the next tick, never inside the click event that is still being handled.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || topOf(player) != crate.inventory) {
                return;
            }
            List<GiftRecord> more = plugin.getGiftManager().getGiftRecords(crate.owner);
            if (!more.isEmpty()) {
                open(player, more);
            } else {
                player.closeInventory();
                plugin.getMessages().send(player, "redeem.success");
            }
        });
    }

    private void closeLater(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Inventory top = topOf(player);
            if (top != null && top.getHolder() instanceof Crate) {
                player.closeInventory();
            }
        });
    }

    private void celebrate(Player player) {
        if (!plugin.getConfig().getBoolean("crate.effects", true)) {
            return;
        }
        Location at = player.getLocation().add(0, 1, 0);
        player.playSound(at, Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        player.spawnParticle(Particle.HAPPY_VILLAGER, at, 20, 0.5, 0.5, 0.5);
    }

    /** The crate the player is looking at, or null. Used by the tests. */
    public static Crate openCrate(Player player) {
        Inventory top = topOf(player);
        return top != null && top.getHolder() instanceof Crate crate ? crate : null;
    }
}
