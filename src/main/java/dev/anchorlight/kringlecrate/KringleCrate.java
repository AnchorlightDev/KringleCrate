package dev.anchorlight.kringlecrate;

import dev.anchorlight.kringlecrate.commands.BaseCommand;
import dev.anchorlight.kringlecrate.commands.GiftsCommand;
import dev.anchorlight.kringlecrate.commands.JoinCommand;
import dev.anchorlight.kringlecrate.commands.KcCommand;
import dev.anchorlight.kringlecrate.commands.LeaveCommand;
import dev.anchorlight.kringlecrate.commands.RedeemCommand;
import dev.anchorlight.kringlecrate.commands.ReloadCommand;
import dev.anchorlight.kringlecrate.commands.ResetCommand;
import dev.anchorlight.kringlecrate.commands.RevealCommand;
import dev.anchorlight.kringlecrate.commands.StatusCommand;
import dev.anchorlight.kringlecrate.commands.SubmitCommand;
import dev.anchorlight.kringlecrate.commands.UnsubmitCommand;
import dev.anchorlight.kringlecrate.commands.WishlistCommand;
import dev.anchorlight.kringlecrate.listeners.CrateDrop;
import dev.anchorlight.kringlecrate.listeners.CrateMenu;
import dev.anchorlight.kringlecrate.listeners.LoginReminderListener;
import dev.anchorlight.kringlecrate.utils.*;
import dev.anchorlight.stonelib.command.CommandRouter;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.economy.EconomyService;
import dev.anchorlight.stonelib.message.MessageService;
import dev.anchorlight.stonelib.yaml.YamlStore;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Collection;

/**
 * The plugin's entry point. Builds the managers that read and write gifts.yml, registers the
 * {@code /kc} sub-commands and the listeners, and hands those pieces out through getters.
 *
 * <p>All event data (participants, pairings, wishlists, gifts) lives in one file, gifts.yml, held
 * in memory by {@link YamlStore} and saved after every change.
 */
public class KringleCrate extends JavaPlugin {

    static final String GIFTS_FILE = "gifts.yml";

    /**
     * The admin permission. Its node is named "override" because it started out as a way past the
     * event dates; it now also unlocks the admin commands.
     */
    public static final String ADMIN_PERMISSION = "kringlecrate.override";

    private YamlStore giftStore;
    // Static only because getGiftManager() is static (public API, so left as is).
    private static GiftManager giftManager;
    private ParticipantManager participantManager;
    private WishlistManager wishlistManager;
    private BaseManager baseManager;
    private EconomyService economyService;

    private MessageService messages;
    private EventSchedule schedule;
    private CrateMenu crateMenu;
    private CrateDrop crateDrop;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        // YamlStore (via Bukkit's YamlConfiguration) loads an unparseable file as EMPTY and logs it.
        // The next save would then overwrite every participant, assignment, wishlist and gift with
        // that empty state. Refuse to start instead, so an admin can repair the file first.
        File giftsFile = new File(getDataFolder(), GIFTS_FILE);
        if (!isReadable(giftsFile)) {
            getLogger().severe("[KringleCrate] " + GIFTS_FILE + " exists but cannot be parsed. KringleCrate is"
                    + " disabling itself so the file is not overwritten. Fix or restore " + giftsFile.getPath()
                    + " and restart.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        giftStore = new YamlStore(this, GIFTS_FILE, 1);
        giftStore.load();
        giftManager = new GiftManager(this);
        participantManager = new ParticipantManager(this);
        wishlistManager = new WishlistManager(this);
        baseManager = new BaseManager(this);
        economyService = new EconomyService(this);
        schedule = new EventSchedule(this);

        // StoneLib: MiniMessage-backed messages.yml (copied/merged from the jar on first load).
        messages = new MessageService(this, "messages.yml");

        // The economy plugin behind Vault (EssentialsX, CMI, ...) may enable after us, so check once
        // the server has finished loading plugins rather than only here; getEconomyService() also
        // retries on demand.
        if (!economyService.setup()) {
            getServer().getScheduler().runTask(this, () -> {
                if (!economyService.setup()) {
                    getLogger().warning("[KringleCrate] Vault economy not detected. Currency gifts will be disabled.");
                }
            });
        }

        giftManager.backfillGivers();

        crateMenu = new CrateMenu(this);
        getServer().getPluginManager().registerEvents(crateMenu, this);
        crateDrop = new CrateDrop(this);
        getServer().getPluginManager().registerEvents(crateDrop, this);
        crateDrop.start();
        getServer().getPluginManager().registerEvents(new LoginReminderListener(this), this);

        registerCommands();
    }

    @Override
    public void onDisable() {
        if (crateDrop != null) {
            crateDrop.removeAll();
        }
        // Every change saves straight away; this only retries one whose save failed.
        if (giftStore != null) {
            giftStore.saveIfDirty();
        }
    }

    private static boolean isReadable(File file) {
        if (!file.isFile()) {
            return true; // missing is fine: the store starts empty
        }
        try {
            new YamlConfiguration().load(file);
            return true;
        } catch (IOException | InvalidConfigurationException e) {
            return false;
        }
    }

    private void registerCommands() {
        // StoneLib command router: sub-command dispatch, permission + player-only checks, tab
        // completion. The router's own replies are routed back through messages.yml.
        CommandRouter router = new CommandRouter(this, "kc");
        router.feedback(new CommandRouter.Feedback() {
            @Override
            public void usage(CommandSender sender, String rootLabel, Collection<String> visibleNames) {
                messages.send(sender, "usage", String.join("|", visibleNames));
            }

            @Override
            public void unknown(CommandSender sender, String rootLabel, String input) {
                messages.send(sender, "unknown-subcommand", input);
            }

            @Override
            public void noPermission(CommandSender sender, SubCommand sub) {
                messages.send(sender, "no-permission");
            }

            @Override
            public void playersOnly(CommandSender sender, SubCommand sub) {
                messages.send(sender, "players-only");
            }
        });

        router.register(new JoinCommand(this));
        router.register(new LeaveCommand(this));
        router.register(new RevealCommand(this));
        router.register(new SubmitCommand(this));
        router.register(new UnsubmitCommand(this));
        router.register(new RedeemCommand(this));
        router.register(new GiftsCommand(this));
        router.register(new ResetCommand(this));
        router.register(new WishlistCommand(this));
        router.register(new BaseCommand(this));
        router.register(new StatusCommand(this));
        router.register(new ReloadCommand(this));

        KcCommand executor = new KcCommand(router);
        PluginCommand kc = getCommand("kc");
        if (kc == null) {
            getLogger().severe("[KringleCrate] Command 'kc' is missing from plugin.yml; commands will not work.");
            return;
        }
        kc.setExecutor(executor);
        kc.setTabCompleter(executor);
    }

    public MessageService getMessages() {
        return messages;
    }

    public EventSchedule getSchedule() {
        return schedule;
    }

    public CrateMenu getCrateMenu() {
        return crateMenu;
    }

    public CrateDrop getCrateDrop() {
        return crateDrop;
    }

    public YamlStore getGiftStore() {
        return giftStore;
    }

    public static GiftManager getGiftManager() {
        return giftManager;
    }

    public ParticipantManager getParticipantManager() {
        return participantManager;
    }

    public WishlistManager getWishlistManager() {
        return wishlistManager;
    }

    public BaseManager getBaseManager() {
        return baseManager;
    }

    /** True when recipients are shown who each gift is from. Off unless an admin turns it on. */
    public boolean revealsSenders() {
        return getConfig().getBoolean("reveal-senders", false);
    }

    /**
     * The economy, re-resolved on demand while none is attached: an economy plugin that registered
     * with Vault after we enabled (or was reloaded) is picked up without a restart.
     */
    public EconomyService getEconomyService() {
        if (economyService != null && !economyService.isAvailable()) {
            economyService.setup();
        }
        return economyService;
    }
}
