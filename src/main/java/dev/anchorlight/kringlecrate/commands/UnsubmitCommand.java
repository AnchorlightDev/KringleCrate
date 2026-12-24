package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.Display;
import dev.anchorlight.kringlecrate.utils.GiftManager;
import dev.anchorlight.kringlecrate.utils.GiftManager.GiftRecord;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.economy.EconomyService;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * {@code /kc unsubmit} takes back the most recently submitted gift. Open during the same window
 * as {@code /kc submit}: from the reveal date until redemption starts. The gift is removed from
 * storage and saved BEFORE the item or money is returned, following the same save-first rule as
 * the rest of the gift pipeline.
 */
public class UnsubmitCommand implements SubCommand {

    private final KringleCrate plugin;

    public UnsubmitCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "unsubmit";
    }

    @Override
    public String getDescription() {
        return "Take back your most recently submitted gift.";
    }

    @Override
    public boolean playerOnly() {
        return true;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Player player = (Player) sender;
        MessageService messages = plugin.getMessages();
        String playerUUID = player.getUniqueId().toString();
        boolean override = player.hasPermission(KringleCrate.ADMIN_PERMISSION);

        if (!override && plugin.getSchedule().isBeforeRevealDate()) {
            messages.send(player, "unsubmit.before-reveal", plugin.getSchedule().formattedRevealDate());
            return;
        }

        if (!override && plugin.getSchedule().hasRedemptionStarted()) {
            messages.send(player, "unsubmit.redemption-started");
            return;
        }

        String assignedPlayer = plugin.getParticipantManager().getAssignedPlayer(playerUUID);
        if (assignedPlayer == null) {
            messages.send(player, "unsubmit.no-recipient");
            return;
        }

        UUID recipientUUID = UUID.fromString(assignedPlayer);
        GiftManager gifts = plugin.getGiftManager();
        List<GiftRecord> records = gifts.getGiftRecords(recipientUUID);

        GiftRecord lastFromSender = null;
        for (int i = records.size() - 1; i >= 0; i--) {
            if (records.get(i).isFrom(player.getUniqueId(), player.getName())) {
                lastFromSender = records.get(i);
                break;
            }
        }

        if (lastFromSender == null) {
            messages.send(player, "unsubmit.none");
            return;
        }

        EconomyService economy = plugin.getEconomyService();
        if (lastFromSender.getType() == GiftManager.GiftType.CURRENCY
                && (economy == null || !economy.isAvailable())) {
            messages.send(player, "submit.currency-unavailable");
            return;
        }

        switch (gifts.take(recipientUUID, lastFromSender)) {
            case SAVE_FAILED -> {
                messages.send(player, "unsubmit.error");
                return;
            }
            case GONE -> {
                messages.send(player, "unsubmit.none");
                return;
            }
            case TAKEN -> {
                // Removed from disk; now return it.
            }
        }

        String what;
        if (lastFromSender.getType() == GiftManager.GiftType.ITEM) {
            ItemStack item = lastFromSender.getItem();
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
            for (ItemStack dropped : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), dropped);
            }
            what = Display.itemWithAmount(item);
        } else {
            if (!economy.deposit(player, lastFromSender.getCurrencyAmount())) {
                gifts.giveBack(recipientUUID, lastFromSender);
                messages.send(player, "unsubmit.error");
                plugin.getLogger().severe("[UNSUBMIT] Currency refund to " + player.getName()
                        + " failed; gift restored for retry.");
                return;
            }
            what = economy.format(lastFromSender.getCurrencyAmount());
        }

        boolean stillHasGifts = gifts.getGiftRecords(recipientUUID).stream()
                .anyMatch(r -> r.isFrom(player.getUniqueId(), player.getName()));
        if (!stillHasGifts) {
            gifts.removeGiver(player.getUniqueId());
        }

        messages.send(player, "unsubmit.success", what);
        plugin.getLogger().info("[UNSUBMIT] " + player.getName() + " took back " + what
                + " (recipient: " + Display.playerName(recipientUUID) + ").");
    }
}
