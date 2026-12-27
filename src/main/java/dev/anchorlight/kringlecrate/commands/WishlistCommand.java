package dev.anchorlight.kringlecrate.commands;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.Display;
import dev.anchorlight.kringlecrate.utils.ParticipantManager;
import dev.anchorlight.kringlecrate.utils.WishlistManager;
import dev.anchorlight.stonelib.command.SubCommand;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * {@code /kc wishlist [view|add|remove]}: a participant's own list of gift ideas, editable at any
 * stage. Admins can also run {@code /kc wishlist view <player>} to read anyone's.
 */
public class WishlistCommand implements SubCommand {

    private final KringleCrate plugin;

    public WishlistCommand(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "wishlist";
    }

    @Override
    public String getUsage() {
        return "/kc wishlist <view [player]|add|remove> [item]";
    }

    @Override
    public String getDescription() {
        return "View or edit your wishlist.";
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
        WishlistManager wishlistManager = plugin.getWishlistManager();
        UUID playerUUID = player.getUniqueId();

        // Admin lookup of someone else's list. Checked before the join check: admins need not be
        // taking part to moderate wishlists.
        if (args.length >= 2 && args[0].equalsIgnoreCase("view")) {
            viewOther(player, args[1]);
            return;
        }

        if (!participantManager.getParticipants().contains(playerUUID.toString())) {
            messages.send(player, "wishlist.not-joined");
            return;
        }

        wishlistManager.initializeWishlist(playerUUID);

        if (args.length == 0 || args[0].equalsIgnoreCase("view")) {
            sendWishlist(player, playerUUID);
            return;
        }

        switch (args[0].toLowerCase()) {
            case "add":
                handleAdd(player, playerUUID, args);
                return;
            case "remove":
                handleRemove(player, playerUUID, args);
                return;
            default:
                messages.send(player, "wishlist.usage");
        }
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return Tab.filter(Arrays.asList("view", "add", "remove"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("remove") && sender instanceof Player player) {
            return Tab.filter(plugin.getWishlistManager().getWishlist(player.getUniqueId()), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("view") && sender.hasPermission(KringleCrate.ADMIN_PERMISSION)) {
            List<String> names = new ArrayList<>();
            for (String id : plugin.getParticipantManager().getParticipants()) {
                UUID uuid = parseUuid(id);
                if (uuid != null) {
                    names.add(Display.playerName(uuid));
                }
            }
            return Tab.filter(names, args[1]);
        }
        return List.of();
    }

    /** Admin-only: show a participant's wishlist by name. Only participants can be looked up. */
    private void viewOther(Player viewer, String name) {
        MessageService messages = plugin.getMessages();
        if (!viewer.hasPermission(KringleCrate.ADMIN_PERMISSION)) {
            messages.send(viewer, "no-permission");
            return;
        }

        UUID target = null;
        for (String id : plugin.getParticipantManager().getParticipants()) {
            UUID uuid = parseUuid(id);
            if (uuid != null && Display.playerName(uuid).equalsIgnoreCase(name)) {
                target = uuid;
                break;
            }
        }
        if (target == null) {
            messages.send(viewer, "wishlist.player-not-found", name);
            return;
        }

        String targetName = Display.playerName(target);
        List<String> wishlist = plugin.getWishlistManager().getWishlist(target);
        if (wishlist.isEmpty()) {
            messages.send(viewer, "reveal.wishlist-empty", targetName);
            BaseCommand.sendBase(plugin, viewer, target);
            return;
        }
        messages.send(viewer, "reveal.wishlist-header", targetName);
        for (String entry : wishlist) {
            messages.send(viewer, "reveal.wishlist-entry", entry);
        }
        BaseCommand.sendBase(plugin, viewer, target);
    }

    /** The UUID in {@code id}, or null if it is not one (a hand-edited gifts.yml). */
    private static UUID parseUuid(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void handleAdd(Player player, UUID playerUUID, String[] args) {
        MessageService messages = plugin.getMessages();
        if (args.length < 2) {
            messages.send(player, "wishlist.add-usage");
            return;
        }

        String wish = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        if (wish.isEmpty()) {
            messages.send(player, "wishlist.add-blank");
            return;
        }

        switch (plugin.getWishlistManager().addItem(playerUUID, wish)) {
            case UNCHANGED -> {
                messages.send(player, "wishlist.add-duplicate");
                return;
            }
            case SAVE_FAILED -> {
                messages.send(player, "save-error");
                return;
            }
            case CHANGED -> {
                // fall through to the success message
            }
        }

        messages.send(player, "wishlist.add-success", wish);
    }

    private void handleRemove(Player player, UUID playerUUID, String[] args) {
        MessageService messages = plugin.getMessages();
        if (args.length < 2) {
            messages.send(player, "wishlist.remove-usage");
            return;
        }

        String wish = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        switch (plugin.getWishlistManager().removeItem(playerUUID, wish)) {
            case UNCHANGED -> {
                messages.send(player, "wishlist.remove-nomatch");
                return;
            }
            case SAVE_FAILED -> {
                messages.send(player, "save-error");
                return;
            }
            case CHANGED -> {
                // fall through to the success message
            }
        }

        messages.send(player, "wishlist.remove-success", wish);
    }

    private void sendWishlist(Player player, UUID playerUUID) {
        MessageService messages = plugin.getMessages();
        List<String> wishlist = plugin.getWishlistManager().getWishlist(playerUUID);
        if (wishlist.isEmpty()) {
            messages.send(player, "wishlist.empty");
            return;
        }

        messages.send(player, "wishlist.header");
        for (String entry : wishlist) {
            messages.send(player, "wishlist.entry", entry);
        }
    }
}
