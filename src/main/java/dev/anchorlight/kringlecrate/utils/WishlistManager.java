package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.yaml.YamlStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Each participant's gift ideas, stored in gifts.yml under {@code wishlists.<uuid>} as a list of
 * strings. Entries are compared ignoring case, so "Cake" and "cake" count as the same wish.
 */
public class WishlistManager {

    private final KringleCrate plugin;

    public WishlistManager(KringleCrate plugin) {
        this.plugin = plugin;
    }

    private YamlStore store() {
        return plugin.getGiftStore();
    }

    /** The outcome of an add or remove. */
    public enum Edit {
        /** The list changed and was saved. */
        CHANGED,
        /** Nothing to do: a duplicate or blank add, or a remove that matched nothing. */
        UNCHANGED,
        /** The save failed; the list is as it was. */
        SAVE_FAILED
    }

    public void initializeWishlist(UUID playerUUID) {
        YamlStore store = store();
        String path = getWishlistPath(playerUUID);
        if (!store.contains(path)) {
            store.set(path, new ArrayList<String>());
            store.save();
        }
    }

    public List<String> getWishlist(UUID playerUUID) {
        List<String> wishlist = store().getStringList(getWishlistPath(playerUUID));
        return Collections.unmodifiableList(new ArrayList<>(wishlist));
    }

    /** Adds {@code wish}. UNCHANGED if it is blank or already on the list. */
    public Edit addItem(UUID playerUUID, String wish) {
        List<String> before = store().getStringList(getWishlistPath(playerUUID));
        String normalizedWish = wish.trim();
        if (normalizedWish.isEmpty()) {
            return Edit.UNCHANGED;
        }

        for (String entry : before) {
            if (entry.equalsIgnoreCase(normalizedWish)) {
                return Edit.UNCHANGED;
            }
        }

        List<String> wishlist = new ArrayList<>(before);
        wishlist.add(normalizedWish);
        return saveOrRollBack(playerUUID, wishlist, before);
    }

    /** Removes every entry matching {@code wish}, ignoring case. UNCHANGED if none matched. */
    public Edit removeItem(UUID playerUUID, String wish) {
        List<String> before = store().getStringList(getWishlistPath(playerUUID));
        String normalizedWish = wish.trim();
        List<String> wishlist = new ArrayList<>(before);
        if (!wishlist.removeIf(entry -> entry.equalsIgnoreCase(normalizedWish))) {
            return Edit.UNCHANGED;
        }
        return saveOrRollBack(playerUUID, wishlist, before);
    }

    private Edit saveOrRollBack(UUID playerUUID, List<String> after, List<String> before) {
        YamlStore store = store();
        store.set(getWishlistPath(playerUUID), after);
        if (store.save()) {
            return Edit.CHANGED;
        }
        store.set(getWishlistPath(playerUUID), before);
        plugin.getLogger().severe("Could not save a wishlist change for " + playerUUID + "; it was not made.");
        return Edit.SAVE_FAILED;
    }

    private String getWishlistPath(UUID playerUUID) {
        return "wishlists." + playerUUID;
    }
}
