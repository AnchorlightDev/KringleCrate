package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.yaml.YamlStore;

import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.UUID;

/**
 * Where each participant would like deliveries, for gifts that cannot be held (a mob, say). Optional
 * free text, stored in gifts.yml under {@code bases.<uuid>}. A base set by standing at it also has an
 * exact landing spot for the crate, under {@code base-spots.<uuid>}.
 */
public class BaseManager {

    private final KringleCrate plugin;

    public BaseManager(KringleCrate plugin) {
        this.plugin = plugin;
    }

    /** The player's base location, or null if they have not shared one. */
    public String getBase(UUID playerUUID) {
        return plugin.getGiftStore().getString(path(playerUUID), null);
    }

    /** Where the player's crate lands, or null if they have no exact spot or its world is not loaded. */
    public Location getSpot(UUID playerUUID) {
        String[] parts = plugin.getGiftStore().getString(spotPath(playerUUID), "").split(" ", 4);
        if (parts.length != 4) {
            return null;
        }
        World world = plugin.getServer().getWorld(parts[3]);
        if (world == null) {
            return null;
        }
        try {
            return new Location(world, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (NumberFormatException e) {
            return null; // hand-edited gifts.yml
        }
    }

    /** True when nothing is above the block at {@code at}, so a crate can fall onto it. */
    public static boolean seesSky(Location at) {
        // "At or below" rather than "below": standing on a slab, your feet are in the slab's block.
        return at.getWorld().getHighestBlockYAt(at.getBlockX(), at.getBlockZ(), HeightMap.MOTION_BLOCKING)
                <= at.getBlockY();
    }

    /** Sets the base to an exact place, which is also where the crate lands. False if not saved. */
    public boolean setBaseAt(UUID playerUUID, Location at) {
        String coordinates = at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
        String world = at.getWorld().getName();
        return save(playerUUID, coordinates + " in " + world, coordinates + " " + world);
    }

    /**
     * Sets the player's base location in words, or removes it when {@code location} is null. Either
     * way there is no longer an exact spot for a crate to land on.
     *
     * @return false if the save failed, in which case nothing has changed
     */
    public boolean setBase(UUID playerUUID, String location) {
        return save(playerUUID, location, null);
    }

    private boolean save(UUID playerUUID, String location, String spot) {
        YamlStore store = plugin.getGiftStore();
        String before = getBase(playerUUID);
        String spotBefore = store.getString(spotPath(playerUUID), null);
        store.set(path(playerUUID), location);
        store.set(spotPath(playerUUID), spot);
        if (store.save()) {
            return true;
        }
        store.set(path(playerUUID), before);
        store.set(spotPath(playerUUID), spotBefore);
        plugin.getLogger().severe("Could not save a base location change for " + playerUUID + "; it was not made.");
        return false;
    }

    private static String path(UUID playerUUID) {
        return "bases." + playerUUID;
    }

    private static String spotPath(UUID playerUUID) {
        return "base-spots." + playerUUID;
    }
}
