package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.storage.ItemCodec;
import dev.anchorlight.stonelib.yaml.YamlStore;
import org.bukkit.inventory.ItemStack;

import java.util.*;

public class GiftManager {
    private final KringleCrate plugin;

    public GiftManager(KringleCrate plugin) {
        this.plugin = plugin;
    }

    private YamlStore store() {
        return plugin.getGiftStore();
    }

    private static String path(UUID recipientUUID) {
        return "gifts." + recipientUUID;
    }

    /**
     * Stores an item gift for {@code recipient}.
     *
     * @return true when the gift reached disk. False means the save failed and the gift was rolled
     *         back, so the caller must not take the item from the sender.
     */
    public boolean saveGiftSubmission(String recipient, String senderName, ItemStack gift) {
        Map<String, Object> giftData = new HashMap<>();
        giftData.put("type", GiftType.ITEM.name());
        giftData.put("item", ItemCodec.encode(gift));
        giftData.put("sender", senderName);

        boolean saved = appendGift(UUID.fromString(recipient), giftData);
        if (saved) {
            plugin.getLogger().info("[KringleCrate] [SAVE] Item gift saved for recipient " + recipient + ": " + giftData);
        }
        return saved;
    }

    /**
     * Stores a currency gift for {@code recipient}.
     *
     * @return true when the gift reached disk. False means the save failed and the gift was rolled
     *         back, so the caller must refund the sender.
     */
    public boolean saveCurrencyGift(String recipient, String senderName, double amount) {
        Map<String, Object> giftData = new HashMap<>();
        giftData.put("type", GiftType.CURRENCY.name());
        giftData.put("amount", amount);
        giftData.put("sender", senderName);

        boolean saved = appendGift(UUID.fromString(recipient), giftData);
        if (saved) {
            plugin.getLogger().info("[KringleCrate] [SAVE] Currency gift saved for recipient " + recipient + ": " + amount);
        }
        return saved;
    }

    // YamlStore.save() never throws: it logs and returns false. Check it, and undo the in-memory
    // append on failure, so a gift is never acknowledged (and the item or money taken) when it would
    // vanish on the next restart.
    private boolean appendGift(UUID recipientUUID, Map<String, Object> giftData) {
        String basePath = path(recipientUUID);
        List<?> existing = store().raw().getList(basePath);

        List<Object> gifts = existing == null ? new ArrayList<>() : new ArrayList<>(existing);
        gifts.add(giftData);
        store().set(basePath, gifts);

        if (store().save()) {
            return true;
        }
        store().set(basePath, existing == null ? null : new ArrayList<>(existing));
        plugin.getLogger().severe("[KringleCrate] [SAVE] Could not save gift for recipient " + recipientUUID
                + "; the gift was not accepted.");
        return false;
    }

    public List<GiftRecord> getGiftRecords(UUID recipientUUID) {
        List<GiftRecord> giftRecords = new ArrayList<>();
        for (Object entry : rawEntries(recipientUUID)) {
            GiftRecord record = parse(recipientUUID, entry, true);
            if (record != null) {
                giftRecords.add(record);
            }
        }
        return giftRecords;
    }

    /** A copy of the stored entries, exactly as stored, for {@link #restore} to put back. */
    public List<Object> snapshot(UUID recipientUUID) {
        List<?> raw = store().raw().getList(path(recipientUUID));
        return raw == null ? null : new ArrayList<>(raw);
    }

    /** Puts back a {@link #snapshot}, undoing a redeem that could not complete. */
    public boolean restore(UUID recipientUUID, List<Object> snapshot) {
        store().set(path(recipientUUID), snapshot == null ? null : new ArrayList<>(snapshot));
        boolean saved = store().save();
        if (!saved) {
            plugin.getLogger().severe("[KringleCrate] [RESTORE] Could not save restored gifts for recipient "
                    + recipientUUID + "; they are held in memory and will be retried at shutdown.");
        }
        return saved;
    }

    /**
     * Removes every gift that {@link #getGiftRecords} could read, keeping any it could not (a
     * corrupt or hand-edited entry) so an admin can recover it rather than it being silently deleted.
     *
     * @return true when the removal reached disk. On false nothing should be handed out: the gifts
     *         are still on disk and would be redeemable again after a restart.
     */
    public boolean clearRedeemed(UUID recipientUUID) {
        List<Object> unreadable = new ArrayList<>();
        for (Object entry : rawEntries(recipientUUID)) {
            if (parse(recipientUUID, entry, false) == null) {
                unreadable.add(entry);
            }
        }
        store().set(path(recipientUUID), unreadable.isEmpty() ? null : unreadable);
        if (!unreadable.isEmpty()) {
            plugin.getLogger().warning("[KringleCrate] [CLEAR] Kept " + unreadable.size()
                    + " unreadable gift entr" + (unreadable.size() == 1 ? "y" : "ies") + " for recipient "
                    + recipientUUID + " in gifts.yml for manual recovery.");
        }
        boolean saved = store().save();
        if (saved) {
            plugin.getLogger().info("[KringleCrate] [CLEAR] Cleared redeemed gifts for recipient: " + recipientUUID);
        }
        return saved;
    }

    private List<?> rawEntries(UUID recipientUUID) {
        List<?> raw = store().raw().getList(path(recipientUUID));
        return raw == null ? List.of() : raw;
    }

    /** Reads one stored entry, or returns null when it cannot be turned into a gift. */
    private GiftRecord parse(UUID recipientUUID, Object entry, boolean log) {
        if (!(entry instanceof Map<?, ?> giftData)) {
            if (log) {
                plugin.getLogger().warning("[KringleCrate] Unexpected gift entry for recipient " + recipientUUID + ": " + entry);
            }
            return null;
        }

        Object typeRaw = giftData.get("type");
        String typeValue = typeRaw == null ? GiftType.ITEM.name() : String.valueOf(typeRaw);
        GiftType type = GiftType.ITEM;
        try {
            type = GiftType.valueOf(typeValue.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            if (log) {
                plugin.getLogger().warning("[KringleCrate] Unknown gift type '" + typeValue + "' for recipient " + recipientUUID);
            }
        }

        Object senderRaw = giftData.get("sender");
        String sender = senderRaw == null ? "Unknown" : String.valueOf(senderRaw);

        if (type == GiftType.CURRENCY) {
            Object amountObj = giftData.get("amount");
            if (amountObj instanceof Number number && Double.isFinite(number.doubleValue()) && number.doubleValue() > 0) {
                return GiftRecord.currency(number.doubleValue(), sender);
            }
            if (log) {
                plugin.getLogger().warning("[KringleCrate] Invalid currency data for recipient " + recipientUUID);
            }
            return null;
        }

        Object serializedItem = giftData.get("item");
        ItemStack gift = null;
        if (serializedItem instanceof String encoded) {
            try {
                gift = ItemCodec.decode(encoded);
            } catch (IllegalArgumentException e) {
                if (log) {
                    plugin.getLogger().warning("[KringleCrate] Could not decode stored gift item for recipient "
                            + recipientUUID + ": " + e.getMessage());
                }
            }
        } else if (serializedItem instanceof ItemStack legacy) {
            // Legacy format: item stored as a nested ItemStack before the move to ItemCodec.
            gift = legacy;
        }
        if (gift == null || gift.getType().isAir()) {
            if (log) {
                plugin.getLogger().warning("[KringleCrate] Unexpected item format for recipient UUID: " + recipientUUID);
            }
            return null;
        }
        return GiftRecord.item(gift.clone(), sender);
    }

    public enum GiftType {
        ITEM,
        CURRENCY
    }

    public static class GiftRecord {
        private final GiftType type;
        private final ItemStack item;
        private final double currencyAmount;
        private final String sender;

        private GiftRecord(GiftType type, ItemStack item, double currencyAmount, String sender) {
            this.type = type;
            this.item = item;
            this.currencyAmount = currencyAmount;
            this.sender = sender;
        }

        public static GiftRecord item(ItemStack item, String sender) {
            return new GiftRecord(GiftType.ITEM, item, 0, sender);
        }

        public static GiftRecord currency(double amount, String sender) {
            return new GiftRecord(GiftType.CURRENCY, null, amount, sender);
        }

        public GiftType getType() {
            return type;
        }

        public ItemStack getItem() {
            return item == null ? null : item.clone();
        }

        public double getCurrencyAmount() {
            return currencyAmount;
        }

        public String getSender() {
            return sender;
        }
    }

}
