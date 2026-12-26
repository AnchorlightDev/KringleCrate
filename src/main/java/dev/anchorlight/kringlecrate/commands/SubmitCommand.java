package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.Display;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.economy.EconomyService;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.UUID;

/**
 * {@code /kc submit} sends the stack in the player's main hand to their recipient, and
 * {@code /kc submit currency <amount>} sends money. Open from the reveal date until redemption
 * starts, then for one late gift from anyone who has not given, until redemption ends. Either way the gift is saved first, and the item or money is only kept if the save worked.
 */
public class SubmitCommand implements SubCommand {

    private final KringleCrate plugin;

    public SubmitCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "submit";
    }

    @Override
    public String getUsage() {
        return "/kc submit [currency <amount>]";
    }

    @Override
    public String getDescription() {
        return "Submit the item in your hand, or currency, as a gift.";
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
            messages.send(player, "submit.before-reveal", plugin.getSchedule().formattedRevealDate());
            return;
        }

        // Once redemption starts, only a Santa who has not given may still send a (late) gift. After
        // redemption-end nobody can: the gift would sit in gifts.yml with no way to redeem it.
        if (!override && plugin.getSchedule().hasRedemptionStarted()
                && !plugin.getGiftManager().canGiveLate(player.getUniqueId())) {
            messages.send(player, "submit.redemption-started");
            return;
        }

        plugin.getLogger().info("Submitting gift for player UUID: " + playerUUID);

        // Make sure the Secret Santa pairing has been generated. Submission opens on the
        // reveal date, which may be before anyone has run /kc reveal, so generate on demand
        // here too rather than relying on /kc reveal to have created the assignments.
        if (!plugin.getParticipantManager().ensureAssignments()) {
            messages.send(player, "save-error");
            return;
        }

        String assignedPlayer = plugin.getParticipantManager().getAssignedPlayer(playerUUID);
        if (assignedPlayer == null) {
            messages.send(player, "submit.no-recipient");
            plugin.getLogger().info("No assigned recipient found for UUID: " + playerUUID);
            return;
        }

        plugin.getLogger().info("Assigned recipient for " + playerUUID + ": " + assignedPlayer);

        if (args.length > 0 && args[0].equalsIgnoreCase("currency")) {
            handleCurrencySubmission(player, assignedPlayer, args);
        } else {
            handleItemSubmission(player, assignedPlayer);
        }
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return Tab.filter(List.of("currency"), args[0]);
        }
        return List.of();
    }

    /** Tells the Santa whether they will be named, and an online recipient that a late gift arrived. */
    private void afterSubmission(Player player, String assignedPlayer) {
        MessageService messages = plugin.getMessages();
        messages.send(player, plugin.revealsSenders() ? "submit.name-shown" : "submit.name-hidden");

        if (plugin.getSchedule().isInRedemptionPeriod()) {
            Player recipient = plugin.getServer().getPlayer(UUID.fromString(assignedPlayer));
            if (recipient != null) {
                messages.send(recipient, "submit.late-arrival");
            }
        }
    }

    private void handleItemSubmission(Player player, String assignedPlayer) {
        MessageService messages = plugin.getMessages();
        ItemStack itemInHand = player.getInventory().getItemInMainHand();
        if (itemInHand.getType().isAir()) {
            messages.send(player, "submit.need-item");
            return;
        }

        String itemDisplayName = Display.itemName(itemInHand);

        boolean saved;
        try {
            saved = plugin.getGiftManager().saveGiftSubmission(assignedPlayer, player.getName(), player.getUniqueId(), itemInHand);
        } catch (Exception e) {
            plugin.getLogger().severe("[KringleCrate] Failed to save item gift for recipient "
                    + assignedPlayer + ": " + e.getMessage());
            saved = false;
        }
        if (!saved) {
            // The gift did not reach disk; leave the item in the player's hand.
            messages.send(player, "submit.error");
            return;
        }

        player.getInventory().setItemInMainHand(null);

        messages.send(player, "submit.item-success", itemDisplayName);
        afterSubmission(player, assignedPlayer);
        plugin.getLogger().info("Gift successfully submitted for recipient UUID: " + assignedPlayer);
    }

    private void handleCurrencySubmission(Player player, String assignedPlayer, String[] args) {
        MessageService messages = plugin.getMessages();
        EconomyService economyService = plugin.getEconomyService();
        if (economyService == null || !economyService.isAvailable()) {
            messages.send(player, "submit.currency-unavailable");
            return;
        }

        if (args.length < 2) {
            messages.send(player, "submit.currency-usage");
            return;
        }

        double amount;
        try {
            amount = Double.parseDouble(args[1]);
        } catch (NumberFormatException e) {
            messages.send(player, "submit.currency-invalid-amount");
            return;
        }

        // Double.parseDouble accepts "NaN"/"Infinity"; reject them before any economy call,
        // since NaN slips past the <= 0 check (every NaN comparison is false).
        if (!Double.isFinite(amount)) {
            messages.send(player, "submit.currency-invalid-amount");
            return;
        }

        if (amount <= 0) {
            messages.send(player, "submit.currency-nonpositive");
            return;
        }

        if (!economyService.has(player, amount)) {
            messages.send(player, "submit.currency-insufficient");
            return;
        }

        if (!economyService.withdraw(player, amount)) {
            messages.send(player, "submit.currency-withdraw-error");
            return;
        }

        boolean saved;
        try {
            saved = plugin.getGiftManager().saveCurrencyGift(assignedPlayer, player.getName(), player.getUniqueId(), amount);
        } catch (Exception e) {
            plugin.getLogger().severe("[KringleCrate] Failed to save currency gift for recipient "
                    + assignedPlayer + ": " + e.getMessage());
            saved = false;
        }
        if (!saved) {
            // Funds were withdrawn but the gift did not reach disk: refund.
            boolean refunded = economyService.deposit(player, amount);
            plugin.getLogger().severe("[KringleCrate] Currency gift for recipient " + assignedPlayer
                    + " not saved; refund of " + amount + " to " + player.getName()
                    + (refunded ? " succeeded." : " FAILED - refund manually."));
            messages.send(player, "submit.error");
            return;
        }

        messages.send(player, "submit.currency-success", economyService.format(amount));
        afterSubmission(player, assignedPlayer);
        plugin.getLogger().info("Currency gift submitted for recipient UUID: " + assignedPlayer + " amount: " + amount);
    }
}
