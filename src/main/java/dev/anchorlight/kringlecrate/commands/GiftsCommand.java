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

import java.util.List;
import java.util.UUID;

/**
 * {@code /kc gifts}: shows the player what they have submitted to their assigned recipient.
 * Available any time the player has an assignment.
 */
public class GiftsCommand implements SubCommand {

    private final KringleCrate plugin;

    public GiftsCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override public String getName() { return "gifts"; }
    @Override public String getDescription() { return "View your submitted gifts."; }
    @Override public boolean playerOnly() { return true; }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Player player = (Player) sender;
        MessageService messages = plugin.getMessages();
        String playerUUID = player.getUniqueId().toString();

        String assignedPlayer = plugin.getParticipantManager().getAssignedPlayer(playerUUID);
        if (assignedPlayer == null) {
            messages.send(player, "gifts.no-recipient");
            return;
        }

        UUID recipientUUID = UUID.fromString(assignedPlayer);
        GiftManager gifts = plugin.getGiftManager();
        List<GiftRecord> records = gifts.getGiftRecords(recipientUUID);

        List<GiftRecord> mine = records.stream()
                .filter(r -> r.getSender().equalsIgnoreCase(player.getName()))
                .toList();

        if (mine.isEmpty()) {
            messages.send(player, "gifts.none");
            return;
        }

        messages.send(player, "gifts.header", String.valueOf(mine.size()));
        EconomyService economy = plugin.getEconomyService();
        for (GiftRecord record : mine) {
            if (record.getType() == GiftManager.GiftType.ITEM) {
                messages.send(player, "gifts.entry", Display.itemWithAmount(record.getItem()));
            } else {
                String amount = economy != null && economy.isAvailable()
                        ? economy.format(record.getCurrencyAmount())
                        : String.valueOf(record.getCurrencyAmount());
                messages.send(player, "gifts.entry", amount);
            }
        }
    }
}
