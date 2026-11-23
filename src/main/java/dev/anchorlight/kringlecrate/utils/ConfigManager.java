package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import org.bukkit.configuration.file.FileConfiguration;


public class ConfigManager {
    private final KringleCrate plugin;

    public ConfigManager(KringleCrate plugin) {
        this.plugin = plugin;
        plugin.saveDefaultConfig();
    }

    public FileConfiguration getConfig() {
        return plugin.getConfig();
    }

    public void saveConfigFile() {
        plugin.saveConfig();
    }
}