package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.DateUtils;
import dev.anchorlight.kringlecrate.utils.ParticipantManager;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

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

        boolean override = player.hasPermission("kringlecrate.override");

        if (!override && DateUtils.isRevealDay()) {
            // Roster closes at the reveal date so assignments cover a fixed set of
            // players; a late joiner would otherwise have no recipient and no gifter.
            messages.send(player, "join.reveal-closed");
            return;
        }

        if (!override && DateUtils.isInRedemptionPeriod()) {
            messages.send(player, "join.redemption-locked");
            plugin.getLogger().info("[JOIN] Join attempt inside redemption period by " + playerUUID + ".");
            return;
        }

        if (override && plugin.getGiftConfigManager().getConfig().contains("assignments")) {
            // An override join after pairings exist will not retroactively receive an
            // assignment; a /kc reset is needed to regenerate pairings for everyone.
            plugin.getLogger().warning("[JOIN] Override join by " + playerUUID
                    + " after assignments were generated; they will have no recipient until /kc reset regenerates pairings.");
        }

        participantManager.addParticipant(playerUUID);
        plugin.getWishlistManager().initializeWishlist(playerUUID);

        messages.send(player, "join.success");
    }
}
