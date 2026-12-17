package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.Display;
import dev.anchorlight.kringlecrate.utils.GiftManager;
import dev.anchorlight.kringlecrate.utils.ParticipantManager;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Admin-only, read-only overview of the event: who is in, who has given, and what is still waiting
 * to be redeemed. Nothing here writes to gifts.yml, including assignments (it never generates them).
 */
public class StatusCommand implements SubCommand {

    private final KringleCrate plugin;

    public StatusCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "status";
    }

    @Override
    public String getPermission() {
        return "kringlecrate.override";
    }

    @Override
    public String getDescription() {
        return "Show who has joined, who has given, and how many gifts are waiting.";
    }

    @Override
    public boolean playerOnly() {
        return false;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        MessageService messages = plugin.getMessages();
        ParticipantManager participants = plugin.getParticipantManager();
        GiftManager gifts = plugin.getGiftManager();

        List<String> ids = participants.getParticipants();
        boolean paired = plugin.getGiftStore().contains("assignments");

        List<String> notGiven = new ArrayList<>();
        int given = 0;
        for (String id : ids) {
            UUID uuid;
            try {
                uuid = UUID.fromString(id);
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (gifts.hasGiven(uuid)) {
                given++;
            } else {
                notGiven.add(Display.playerName(uuid));
            }
        }
        notGiven.sort(String.CASE_INSENSITIVE_ORDER);

        Map<UUID, Integer> pending = gifts.pendingCounts();
        int pendingTotal = pending.values().stream().mapToInt(Integer::intValue).sum();

        messages.send(sender, "status.header", plugin.getSchedule().stage().label());
        messages.send(sender, "status.participants", ids.size(), paired ? "yes" : "no");
        messages.send(sender, "status.given", given, ids.size());
        if (!notGiven.isEmpty()) {
            messages.send(sender, "status.not-given", String.join(", ", notGiven));
        }
        messages.send(sender, "status.pending", pendingTotal, pending.size());
    }
}
