package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.BaseManager;
import dev.anchorlight.kringlecrate.utils.Display;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * {@code /kc base [here|set <location>|clear]}: optionally shares where a participant's base is, so
 * their Santa can deliver something in person. Only their Santa and admins are shown it.
 * {@code here} also marks where their crate of gifts lands, so it must be open to the sky.
 */
public class BaseCommand implements SubCommand {

    private final KringleCrate plugin;

    public BaseCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "base";
    }

    @Override
    public String getUsage() {
        return "/kc base [here|set <location>|clear]";
    }

    @Override
    public String getDescription() {
        return "Share your base location with your Santa.";
    }

    @Override
    public boolean playerOnly() {
        return true;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Player player = (Player) sender;
        MessageService messages = plugin.getMessages();
        UUID id = player.getUniqueId();

        if (!plugin.getParticipantManager().getParticipants().contains(id.toString())) {
            messages.send(player, "base.not-joined");
            return;
        }

        if (args.length == 0) {
            String base = plugin.getBaseManager().getBase(id);
            if (base == null) {
                messages.send(player, "base.none");
            } else {
                messages.send(player, "base.current", base);
            }
            return;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "here" -> {
                if (!BaseManager.seesSky(player.getLocation())) {
                    messages.send(player, "base.no-sky");
                    return;
                }
                if (!plugin.getBaseManager().setBaseAt(id, player.getLocation())) {
                    messages.send(player, "save-error");
                    return;
                }
                messages.send(player, "base.saved", plugin.getBaseManager().getBase(id));
                if (plugin.getConfig().getBoolean("crate-menu", true) && plugin.getConfig().getBoolean("crate.drop", true)) {
                    messages.send(player, "base.landing");
                }
                plugin.getCrateDrop().baseMoved(player);
            }
            case "set" -> {
                String location = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
                if (location.isEmpty()) {
                    messages.send(player, "base.usage");
                } else {
                    save(player, location);
                }
            }
            case "clear" -> messages.send(player,
                    plugin.getBaseManager().setBase(id, null) ? "base.cleared" : "save-error");
            default -> messages.send(player, "base.usage");
        }
    }

    private void save(Player player, String location) {
        if (plugin.getBaseManager().setBase(player.getUniqueId(), location)) {
            plugin.getMessages().send(player, "base.saved", location);
        } else {
            plugin.getMessages().send(player, "save-error");
        }
    }

    /** Shows {@code owner}'s base location to {@code viewer}, or nothing if they have not shared one. */
    static void sendBase(KringleCrate plugin, Player viewer, UUID owner) {
        String base = plugin.getBaseManager().getBase(owner);
        if (base != null) {
            plugin.getMessages().send(viewer, "reveal.base", Display.playerName(owner), base);
        }
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return Tab.filter(List.of("here", "set", "clear"), args[0]);
        }
        return List.of();
    }
}
