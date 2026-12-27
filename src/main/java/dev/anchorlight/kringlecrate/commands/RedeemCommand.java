package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.economy.EconomyService;
import dev.anchorlight.kringlecrate.utils.Display;
import dev.anchorlight.kringlecrate.utils.GiftManager;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * {@code /kc redeem} opens the crate menu (see {@link dev.anchorlight.kringlecrate.listeners.CrateMenu});
 * {@code /kc redeem all}, or {@code crate-menu: false}, hands every gift over at once. Only works
 * inside the redemption window, for admins too.
 */
public class RedeemCommand implements SubCommand {

    private final KringleCrate plugin;

    public RedeemCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "redeem";
    }

    @Override
    public String getPermission() {
        return "kringlecrate.redeem";
    }

    @Override
    public String getUsage() {
        return "/kc redeem [all]";
    }

    @Override
    public String getDescription() {
        return "Redeem the gifts waiting for you during the redemption period.";
    }

    @Override
    public boolean playerOnly() {
        return true;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Player player = (Player) sender;
        MessageService messages = plugin.getMessages();
        GiftManager giftManager = plugin.getGiftManager();
        UUID playerUUID = player.getUniqueId();

        plugin.getLogger().info("[REDEEM] Command triggered by player UUID: " + playerUUID);

        if (!plugin.getSchedule().isInRedemptionPeriod()) {
            String redemptionPeriod = plugin.getSchedule().formattedRedemptionPeriod();
            messages.send(player, "redeem.outside-period", redemptionPeriod);
            plugin.getLogger().info("[REDEEM] Redemption attempt outside period by " + playerUUID + ". Period: " + redemptionPeriod);
            return;
        }

        List<GiftManager.GiftRecord> giftRecords = giftManager.getGiftRecords(playerUUID);
        if (giftRecords.isEmpty()) {
            messages.send(player, "redeem.no-gifts");
            plugin.getLogger().info("[REDEEM] No valid gifts found for player UUID: " + playerUUID);
            return;
        }

        // Default: the crate menu, one present at a time. "/kc redeem all" (or crate-menu: false)
        // hands everything over at once.
        boolean takeAll = args.length > 0 && args[0].equalsIgnoreCase("all");
        if (!takeAll && plugin.getConfig().getBoolean("crate-menu", true)) {
            // At their base, the crate falls from the sky first; anywhere else it just opens.
            if (!plugin.getCrateDrop().drop(player)) {
                plugin.getCrateMenu().open(player, giftRecords);
            }
            return;
        }

        redeemAll(player, giftRecords);
    }

    /**
     * Hands over every gift at once, all or nothing: if there isn't room for every item, or the
     * money can't be paid, nothing is handed over and the gifts stay in gifts.yml.
     */
    private void redeemAll(Player player, List<GiftManager.GiftRecord> giftRecords) {
        MessageService messages = plugin.getMessages();
        GiftManager giftManager = plugin.getGiftManager();
        UUID playerUUID = player.getUniqueId();

        List<ItemStack> itemGifts = giftRecords.stream()
                .filter(record -> record.getType() == GiftManager.GiftType.ITEM)
                .map(GiftManager.GiftRecord::getItem)
                .collect(Collectors.toList());

        int freeSlots = countFreeInventorySlots(player);
        if (freeSlots < itemGifts.size()) {
            messages.send(player, "redeem.not-enough-space");
            plugin.getLogger().info("[REDEEM] Insufficient inventory space for player UUID: " + playerUUID + ". Needed: " + itemGifts.size() + ", Available: " + freeSlots);
            return;
        }

        double totalCurrency = giftRecords.stream()
                .filter(record -> record.getType() == GiftManager.GiftType.CURRENCY)
                .mapToDouble(GiftManager.GiftRecord::getCurrencyAmount)
                .sum();
        boolean hasCurrency = totalCurrency > 0;

        EconomyService economyService = plugin.getEconomyService();
        if (hasCurrency && (economyService == null || !economyService.isAvailable())) {
            messages.send(player, "redeem.currency-unavailable");
            plugin.getLogger().severe("[REDEEM] Currency gifts pending but no economy is available for player UUID: " + playerUUID);
            return;
        }

        // Redeem must be all-or-nothing. Remove the gifts from disk BEFORE handing anything out:
        // if that save fails, nothing has been given and the gifts stay put. Doing it the other way
        // round (deliver, then clear) lets a failed save leave the gifts on disk, redeemable a
        // second time after a restart.
        List<Object> snapshot = giftManager.snapshot(playerUUID);
        if (!giftManager.clearRedeemed(playerUUID)) {
            giftManager.restore(playerUUID, snapshot);
            messages.send(player, "redeem.item-error");
            plugin.getLogger().severe("[REDEEM] Could not save gift removal for player UUID: " + playerUUID + "; nothing was handed out.");
            return;
        }

        // Currency is the only step that can still fail. Nothing has been handed out yet, so put
        // the gifts back for a clean retry.
        if (hasCurrency && !economyService.deposit(player, totalCurrency)) {
            giftManager.restore(playerUUID, snapshot);
            messages.send(player, "redeem.currency-error");
            plugin.getLogger().severe("[REDEEM] Currency deposit failed for player UUID: " + playerUUID + "; gifts restored for retry.");
            return;
        }

        // Place items. The free-slot check above guarantees room, but any overflow is
        // dropped at the player's feet rather than discarded, so a gift can never be lost.
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(itemGifts.toArray(new ItemStack[0]));
        if (overflow != null && !overflow.isEmpty()) {
            for (ItemStack dropped : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), dropped);
            }
            plugin.getLogger().warning("[REDEEM] Inventory overflow for player UUID: " + playerUUID
                    + "; dropped " + overflow.size() + " gift stack(s) at their location.");
        }

        boolean revealSenders = plugin.revealsSenders();
        for (GiftManager.GiftRecord gift : giftRecords) {
            String what = gift.getType() == GiftManager.GiftType.ITEM
                    ? Display.itemWithAmount(gift.getItem())
                    : economyService.format(gift.getCurrencyAmount());
            if (revealSenders) {
                messages.send(player, "redeem.gift-from", what, gift.getSender());
            } else {
                messages.send(player, "redeem.gift", what);
            }
        }

        if (hasCurrency) {
            messages.send(player, "redeem.currency-received", economyService.format(totalCurrency));
        }

        messages.send(player, "redeem.success");
        plugin.getCrateDrop().remove(playerUUID);
        plugin.getLogger().info("[REDEEM] Successfully redeemed gifts for player UUID: " + playerUUID);
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return Tab.filter(List.of("all"), args[0]);
        }
        return List.of();
    }

    private int countFreeInventorySlots(Player player) {
        int freeSlots = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType().isAir()) freeSlots++;
        }
        return freeSlots;
    }
}
