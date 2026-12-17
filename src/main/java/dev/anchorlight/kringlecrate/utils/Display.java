package dev.anchorlight.kringlecrate.utils;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Locale;
import java.util.UUID;

/** Plain-text names for items and players, shared by chat messages and the crate menu. */
public final class Display {

    private Display() {
    }

    /** The item's custom name if it has one, else its material in words ("diamond pickaxe"). */
    public static String itemName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            return PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        }
        return item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** "3x diamond", or just "diamond" for a single item. */
    public static String itemWithAmount(ItemStack item) {
        String name = itemName(item);
        return item.getAmount() > 1 ? item.getAmount() + "x " + name : name;
    }

    /** The player's last known name, from the local cache only, so it never blocks. */
    public static String playerName(UUID id) {
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name != null ? name : "Unknown Player";
    }
}
