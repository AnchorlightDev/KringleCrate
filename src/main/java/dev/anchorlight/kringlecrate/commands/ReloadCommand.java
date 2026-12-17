package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.command.SubCommand;
import org.bukkit.command.CommandSender;

/**
 * Admin-only: re-read config.yml and messages.yml. Event data (gifts.yml) is deliberately not
 * reloaded: it is plugin state, always current in memory, and re-reading it could drop a change
 * whose save had failed.
 */
public class ReloadCommand implements SubCommand {

    private final KringleCrate plugin;

    public ReloadCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "reload";
    }

    @Override
    public String getPermission() {
        return KringleCrate.ADMIN_PERMISSION;
    }

    @Override
    public String getDescription() {
        return "Reload config.yml and messages.yml.";
    }

    @Override
    public boolean playerOnly() {
        return false;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        plugin.reloadConfig();
        plugin.getMessages().reload();
        plugin.getMessages().send(sender, "reload.success", plugin.getSchedule().stage().label());
        plugin.getLogger().info("[RELOAD] config.yml and messages.yml reloaded by " + sender.getName() + ".");
    }
}
