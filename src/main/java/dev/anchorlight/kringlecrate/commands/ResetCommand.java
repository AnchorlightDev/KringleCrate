package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

/** Admin-only: wipe all event state so a fresh Secret Santa can be run (e.g. a new year). */
public class ResetCommand implements SubCommand {

    private final KringleCrate plugin;

    public ResetCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "reset";
    }

    @Override
    public String getPermission() {
        return "kringlecrate.override";
    }

    @Override
    public String getUsage() {
        return "/kc reset confirm";
    }

    @Override
    public String getDescription() {
        return "Clear all event data (participants, assignments, wishlists and gifts) to start fresh.";
    }

    @Override
    public boolean playerOnly() {
        // Admin maintenance command; allow it from the server console too.
        return false;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        MessageService messages = plugin.getMessages();

        // Stateless confirmation: destructive, so require the explicit "confirm" argument.
        if (args.length == 0 || !args[0].equalsIgnoreCase("confirm")) {
            messages.send(sender, "reset.confirm");
            return;
        }

        FileConfiguration config = plugin.getGiftConfigManager().getConfig();
        config.set("participants", null);
        config.set("assignments", null);
        config.set("wishlists", null);
        config.set("gifts", null);
        plugin.getGiftConfigManager().saveConfigFile();

        messages.send(sender, "reset.success");
        plugin.getLogger().warning("[RESET] All event data cleared by " + sender.getName() + ".");
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return Tab.filter(List.of("confirm"), args[0]);
        }
        return List.of();
    }
}
