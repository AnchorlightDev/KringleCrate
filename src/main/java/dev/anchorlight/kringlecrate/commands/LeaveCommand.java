package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * {@code /kc leave}: withdraws the player from the event before pairings are generated.
 * Once assignments exist, leaving would break the gift chain, so it is refused.
 */
public class LeaveCommand implements SubCommand {

    private final KringleCrate plugin;

    public LeaveCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override public String getName() { return "leave"; }
    @Override public String getDescription() { return "Leave the Secret Santa event."; }
    @Override public boolean playerOnly() { return true; }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Player player = (Player) sender;
        MessageService messages = plugin.getMessages();
        UUID playerUUID = player.getUniqueId();

        if (!plugin.getParticipantManager().getParticipants().contains(playerUUID.toString())) {
            messages.send(player, "leave.not-joined");
            return;
        }

        if (plugin.getParticipantManager().hasAssignments()) {
            messages.send(player, "leave.too-late");
            return;
        }

        if (!plugin.getParticipantManager().removeParticipant(playerUUID)) {
            messages.send(player, "save-error");
            return;
        }

        // No clearWishlist() on WishlistManager; remove the key directly.
        plugin.getGiftStore().set("wishlists." + playerUUID, null);
        plugin.getGiftStore().save();

        messages.send(player, "leave.success");
        plugin.getLogger().info("Player " + player.getName() + " (" + playerUUID + ") left the Secret Santa event.");
    }
}
