package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.ParticipantManager;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

/** {@code /kc join}: adds the player to the event. Open until the reveal date. */
public class JoinCommand implements SubCommand {

    private final KringleCrate plugin;

    public JoinCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "join";
    }

    @Override
    public String getDescription() {
        return "Join the Secret Santa event.";
    }

    @Override
    public boolean playerOnly() {
        return true;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Player player = (Player) sender;
        MessageService messages = plugin.getMessages();
        ParticipantManager participantManager = plugin.getParticipantManager();
        UUID playerUUID = player.getUniqueId();

        if (participantManager.getParticipants().contains(playerUUID.toString())) {
            messages.send(player, "join.already");
            return;
        }

        boolean override = player.hasPermission(KringleCrate.ADMIN_PERMISSION);

        // Sign-ups close at the reveal date (and so stay closed through redemption and after), so
        // the pairings cover a fixed set of players. A late joiner would have no recipient and no
        // Santa.
        if (!override && plugin.getSchedule().isRevealDay()) {
            messages.send(player, "join.reveal-closed");
            return;
        }

        if (override && participantManager.hasAssignments()) {
            // An override join after pairings exist will not retroactively receive an
            // assignment; a /kc reset is needed to regenerate pairings for everyone.
            plugin.getLogger().warning("[JOIN] Override join by " + playerUUID
                    + " after assignments were generated; they will have no recipient until /kc reset regenerates pairings.");
        }

        if (!participantManager.addParticipant(playerUUID)) {
            messages.send(player, "save-error");
            return;
        }
        plugin.getWishlistManager().initializeWishlist(playerUUID);

        messages.send(player, "join.success");
        messages.send(player, "join.base-hint");
    }
}
