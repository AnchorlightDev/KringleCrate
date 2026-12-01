package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.yaml.YamlStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class WishlistManager {

    private final KringleCrate plugin;

    public WishlistManager(KringleCrate plugin) {
        this.plugin = plugin;
    }

    private YamlStore store() {
        return plugin.getGiftStore();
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

    public boolean addItem(UUID playerUUID, String wish) {
        YamlStore store = store();
        List<String> wishlist = new ArrayList<>(store.getStringList(getWishlistPath(playerUUID)));
        String normalizedWish = wish.trim();
        if (normalizedWish.isEmpty()) {
            return false;
        }

        for (String entry : wishlist) {
            if (entry.equalsIgnoreCase(normalizedWish)) {
                return false;
            }
        }

        wishlist.add(normalizedWish);
        store.set(getWishlistPath(playerUUID), wishlist);
        store.save();
        return true;
    }

    public boolean removeItem(UUID playerUUID, String wish) {
        YamlStore store = store();
        List<String> wishlist = new ArrayList<>(store.getStringList(getWishlistPath(playerUUID)));
        if (wishlist.isEmpty()) {
            return false;
        }

        String normalizedWish = wish.trim();
        boolean removed = wishlist.removeIf(entry -> entry.equalsIgnoreCase(normalizedWish));
        if (removed) {
            store.set(getWishlistPath(playerUUID), wishlist);
            store.save();
        }
        return removed;
    }

    private String getWishlistPath(UUID playerUUID) {
        return "wishlists." + playerUUID;
    }
}
