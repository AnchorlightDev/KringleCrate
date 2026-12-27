package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.storage.ItemCodec;
import dev.anchorlight.stonelib.yaml.YamlStore;
import org.bukkit.inventory.ItemStack;

import org.bukkit.OfflinePlayer;

import java.util.*;

/**
 * Gifts waiting to be opened, and who has sent one. Stored in gifts.yml as:
 * <pre>
 * gifts:
 *   recipient-uuid:
 *     - {type: ITEM, item: "base64...", sender: Steve, sender-uuid: ...}
 *     - {type: CURRENCY, amount: 250.0, sender: Alex, sender-uuid: ...}
 * givers: [uuid, uuid, ...]
 * </pre>
 *
 * <p>The one rule every method here keeps: nothing changes hands unless gifts.yml was saved first.
 * A gift is saved before the item or money is taken from its Santa, and removed and saved before it
 * is handed to its recipient. Every method that saves returns whether the save worked, so callers
 * know whether to go ahead.
 */
public class GiftManager {

    /** Everyone who has had a gift accepted. Kept after redemption, unlike the gifts themselves. */
    private static final String GIVERS = "givers";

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

    /** True once the player has had at least one gift accepted this event. */
    public boolean hasGiven(UUID playerUUID) {
        return store().getStringList(GIVERS).contains(playerUUID.toString());
    }

    /**
     * True when the player may still send a late gift: redemption is open, they are taking part and
     * nothing of theirs has been accepted yet. One late gift closes it again, because it marks them
     * as having given. Controlled by {@code late-gifts} in config.yml.
     */
    public boolean canGiveLate(UUID playerUUID) {
        return plugin.getConfig().getBoolean("late-gifts", true)
                && plugin.getSchedule().isInRedemptionPeriod()
                && plugin.getParticipantManager().getParticipants().contains(playerUUID.toString())
                && !hasGiven(playerUUID);
    }

    /**
     * Removes a player from the givers list and saves. Used by unsubmit when the sender's last
     * gift has been taken back, so they appear as "not yet given" in status and get login reminders.
     *
     * @return true when the removal reached disk (or the player was not listed).
     */
    public boolean removeGiver(UUID giverId) {
        List<String> givers = new ArrayList<>(store().getStringList(GIVERS));
        if (!givers.remove(giverId.toString())) {
            return true;
        }
        store().set(GIVERS, givers.isEmpty() ? null : givers);
        if (store().save()) {
            return true;
        }
        givers.add(giverId.toString());
        store().set(GIVERS, givers);
        return false;
    }

    /**
     * Rebuilds the givers list from gift records. Gifts submitted before the givers list existed
     * have no entry; this scan adds any sender found in the records but missing from the list.
     * Safe to call on every startup: it only saves when it finds something to add.
     */
    public void backfillGivers() {
        List<String> givers = new ArrayList<>(store().getStringList(GIVERS));
        int before = givers.size();

        // Build a name-to-UUID lookup from participants, for old records without sender-uuid.
        Map<String, String> nameToUUID = new HashMap<>();
        for (String uuidStr : plugin.getParticipantManager().getParticipants()) {
            try {
                OfflinePlayer op = plugin.getServer().getOfflinePlayer(UUID.fromString(uuidStr));
                String name = op.getName();
                if (name != null) {
                    nameToUUID.put(name.toLowerCase(Locale.ROOT), uuidStr);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }

        for (String recipientKey : store().keys("gifts")) {
            try {
                UUID.fromString(recipientKey);
            } catch (IllegalArgumentException e) {
                continue;
            }
            for (Object entry : store().raw().getList("gifts." + recipientKey, List.of())) {
                if (!(entry instanceof Map<?, ?> giftData)) continue;

                // Prefer the UUID field added in 1.0.0; fall back to name matching.
                Object senderUuid = giftData.get("sender-uuid");
                String uuid = senderUuid != null ? String.valueOf(senderUuid) : null;
                if (uuid == null) {
                    Object senderName = giftData.get("sender");
                    if (senderName != null) {
                        uuid = nameToUUID.get(String.valueOf(senderName).toLowerCase(Locale.ROOT));
                    }
                }
                if (uuid != null && !givers.contains(uuid)) {
                    givers.add(uuid);
                }
            }
        }

        int added = givers.size() - before;
        if (added > 0) {
            store().set(GIVERS, givers);
            if (store().save()) {
                plugin.getLogger().info("[KringleCrate] Backfilled " + added
                        + " missing giver(s) into the givers list from gift records.");
            }
        }
    }

    /** Readable gifts still waiting, per recipient, for every recipient that has any. */
    public Map<UUID, Integer> pendingCounts() {
        Map<UUID, Integer> counts = new LinkedHashMap<>();
        for (String key : store().keys("gifts")) {
            UUID recipient;
            try {
                recipient = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            int count = getGiftRecords(recipient).size();
            if (count > 0) {
                counts.put(recipient, count);
            }
        }
        return counts;
    }

    /** Outcome of taking one gift out of storage, for the crate menu. */
    public enum TakeResult {
        /** Removed and saved: hand it over. */
        TAKEN,
        /** Already gone (opened elsewhere, or the event was reset): hand over nothing. */
        GONE,
        /** The removal could not be saved; storage is unchanged: hand over nothing. */
        SAVE_FAILED
    }

    /**
     * Removes the one stored entry behind {@code record} and saves, BEFORE anything is handed out,
     * for the same reason {@link #clearRedeemed} does: a gift delivered while still on disk could be
     * delivered again after a restart. Identical gifts are interchangeable, so the first equal
     * entry is the one removed.
     */
    public TakeResult take(UUID recipientUUID, GiftRecord record) {
        String basePath = path(recipientUUID);
        List<?> existing = store().raw().getList(basePath);
        if (existing == null || record.source == null) {
            return TakeResult.GONE;
        }
        List<Object> remaining = new ArrayList<>(existing);
        if (!remaining.remove(record.source)) {
            return TakeResult.GONE;
        }
        store().set(basePath, remaining.isEmpty() ? null : remaining);
        if (store().save()) {
            return TakeResult.TAKEN;
        }
        store().set(basePath, new ArrayList<>(existing));
        plugin.getLogger().severe("[KringleCrate] [TAKE] Could not save removal of a gift for recipient "
                + recipientUUID + "; nothing was handed out.");
        return TakeResult.SAVE_FAILED;
    }

    /** Puts back one gift taken with {@link #take} whose delivery then failed. */
    public boolean giveBack(UUID recipientUUID, GiftRecord record) {
        String basePath = path(recipientUUID);
        List<?> existing = store().raw().getList(basePath);
        List<Object> gifts = existing == null ? new ArrayList<>() : new ArrayList<>(existing);
        gifts.add(record.source);
        store().set(basePath, gifts);
        boolean saved = store().save();
        if (!saved) {
            plugin.getLogger().severe("[KringleCrate] [TAKE] Could not save a returned gift for recipient "
                    + recipientUUID + "; it is held in memory and will be retried at shutdown.");
        }
        return saved;
    }

    /**
     * Stores an item gift for {@code recipient}.
     *
     * @return true when the gift reached disk. False means the save failed and the gift was rolled
     *         back, so the caller must not take the item from the sender.
     */
    public boolean saveGiftSubmission(String recipient, String senderName, ItemStack gift) {
        return saveGiftSubmission(recipient, senderName, null, gift);
    }

    /** As above, also recording {@code senderId} as having given (for status and reminders). */
    public boolean saveGiftSubmission(String recipient, String senderName, UUID senderId, ItemStack gift) {
        Map<String, Object> giftData = new HashMap<>();
        giftData.put("type", GiftType.ITEM.name());
        giftData.put("item", ItemCodec.encode(gift));
        giftData.put("sender", senderName);
        if (senderId != null) {
            giftData.put("sender-uuid", senderId.toString());
        }

        boolean saved = appendGift(UUID.fromString(recipient), giftData, senderId);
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
        return saveCurrencyGift(recipient, senderName, null, amount);
    }

    /** As above, also recording {@code senderId} as having given (for status and reminders). */
    public boolean saveCurrencyGift(String recipient, String senderName, UUID senderId, double amount) {
        Map<String, Object> giftData = new HashMap<>();
        giftData.put("type", GiftType.CURRENCY.name());
        giftData.put("amount", amount);
        giftData.put("sender", senderName);
        if (senderId != null) {
            giftData.put("sender-uuid", senderId.toString());
        }

        boolean saved = appendGift(UUID.fromString(recipient), giftData, senderId);
        if (saved) {
            plugin.getLogger().info("[KringleCrate] [SAVE] Currency gift saved for recipient " + recipient + ": " + amount);
        }
        return saved;
    }

    // YamlStore.save() never throws: it logs and returns false. Check it, and undo the in-memory
    // append on failure, so a gift is never acknowledged (and the item or money taken) when it would
    // vanish on the next restart.
    //
    // The giver is recorded in the same save as the gift, so "has given" can never disagree with
    // what is on disk. Gifts are removed when redeemed; the givers list is not, so status stays
    // right during and after redemption.
    private boolean appendGift(UUID recipientUUID, Map<String, Object> giftData, UUID giverId) {
        String basePath = path(recipientUUID);
        List<?> existing = store().raw().getList(basePath);
        List<String> giversBefore = store().getStringList(GIVERS);

        List<Object> gifts = existing == null ? new ArrayList<>() : new ArrayList<>(existing);
        gifts.add(giftData);
        store().set(basePath, gifts);
        if (giverId != null && !giversBefore.contains(giverId.toString())) {
            List<String> givers = new ArrayList<>(giversBefore);
            givers.add(giverId.toString());
            store().set(GIVERS, givers);
        }

        if (store().save()) {
            return true;
        }
        store().set(basePath, existing == null ? null : new ArrayList<>(existing));
        store().set(GIVERS, giversBefore.isEmpty() ? null : giversBefore);
        plugin.getLogger().severe("[KringleCrate] [SAVE] Could not save gift for recipient " + recipientUUID
                + "; the gift was not accepted.");
        return false;
    }

    public List<GiftRecord> getGiftRecords(UUID recipientUUID) {
        List<GiftRecord> giftRecords = new ArrayList<>();
        for (Object entry : rawEntries(recipientUUID)) {
            GiftRecord record = parse(recipientUUID, entry, true);
            if (record != null) {
                record.source = entry;
                giftRecords.add(record);
            }
        }
        return giftRecords;
    }

    /** True when at least one readable gift is waiting. Logs nothing, so it is safe to call often. */
    public boolean hasGifts(UUID recipientUUID) {
        for (Object entry : rawEntries(recipientUUID)) {
            if (parse(recipientUUID, entry, false) != null) {
                return true;
            }
        }
        return false;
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

    /**
     * Reads one stored entry, or returns null when it cannot be turned into a gift.
     *
     * @param logProblems whether to log why an entry could not be read (off for a second read of
     *                    the same entries, so each problem is logged once)
     */
    private GiftRecord parse(UUID recipientUUID, Object entry, boolean logProblems) {
        if (!(entry instanceof Map<?, ?> giftData)) {
            if (logProblems) {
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
            if (logProblems) {
                plugin.getLogger().warning("[KringleCrate] Unknown gift type '" + typeValue + "' for recipient " + recipientUUID);
            }
        }

        Object senderRaw = giftData.get("sender");
        String sender = senderRaw == null ? "Unknown" : String.valueOf(senderRaw);
        UUID senderUUID = null;
        Object senderUuidRaw = giftData.get("sender-uuid");
        if (senderUuidRaw != null) {
            try {
                senderUUID = UUID.fromString(String.valueOf(senderUuidRaw));
            } catch (IllegalArgumentException ignored) {
            }
        }

        if (type == GiftType.CURRENCY) {
            Object amountObj = giftData.get("amount");
            if (amountObj instanceof Number number && Double.isFinite(number.doubleValue()) && number.doubleValue() > 0) {
                return GiftRecord.currency(number.doubleValue(), sender, senderUUID);
            }
            if (logProblems) {
                plugin.getLogger().warning("[KringleCrate] Invalid currency data for recipient " + recipientUUID);
            }
            return null;
        }

        Object serializedItem = giftData.get("item");
        ItemStack gift = null;
        if (serializedItem instanceof String encoded) {
            try {
                gift = ItemCodec.decode(encoded);
            } catch (RuntimeException e) {
                // Not only IllegalArgumentException: the server throws other types for bytes that are
                // valid Base64 but not an item. One damaged gift must not block the others.
                if (logProblems) {
                    plugin.getLogger().warning("[KringleCrate] Could not decode stored gift item for recipient "
                            + recipientUUID + ": " + e.getMessage());
                }
            }
        } else if (serializedItem instanceof ItemStack legacy) {
            // Legacy format: item stored as a nested ItemStack before the move to ItemCodec.
            gift = legacy;
        }
        if (gift == null || gift.getType().isAir()) {
            if (logProblems) {
                plugin.getLogger().warning("[KringleCrate] Unexpected item format for recipient UUID: " + recipientUUID);
            }
            return null;
        }
        return GiftRecord.item(gift.clone(), sender, senderUUID);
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
        private final UUID senderUUID;
        /** The stored entry this record was read from, so {@link #take} can remove exactly it. */
        private Object source;

        private GiftRecord(GiftType type, ItemStack item, double currencyAmount, String sender, UUID senderUUID) {
            this.type = type;
            this.item = item;
            this.currencyAmount = currencyAmount;
            this.sender = sender;
            this.senderUUID = senderUUID;
        }

        public static GiftRecord item(ItemStack item, String sender) {
            return new GiftRecord(GiftType.ITEM, item, 0, sender, null);
        }

        public static GiftRecord item(ItemStack item, String sender, UUID senderUUID) {
            return new GiftRecord(GiftType.ITEM, item, 0, sender, senderUUID);
        }

        public static GiftRecord currency(double amount, String sender) {
            return new GiftRecord(GiftType.CURRENCY, null, amount, sender, null);
        }

        public static GiftRecord currency(double amount, String sender, UUID senderUUID) {
            return new GiftRecord(GiftType.CURRENCY, null, amount, sender, senderUUID);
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

        public UUID getSenderUUID() {
            return senderUUID;
        }

        /** True when this gift was sent by {@code playerId}, checking UUID first, name as fallback. */
        public boolean isFrom(UUID playerId, String playerName) {
            if (senderUUID != null) {
                return senderUUID.equals(playerId);
            }
            return sender.equalsIgnoreCase(playerName);
        }
    }

}
