package dev.anchorlight.kringlecrate.listeners;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.EventSchedule;
import dev.anchorlight.kringlecrate.utils.ParticipantManager;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.UUID;

/**
 * Nudges participants on login with the one thing they should do next at this stage of the event.
 * Read-only: it never generates assignments or touches gifts.yml.
 */
public class LoginReminderListener implements Listener {

    /** About two seconds, so the reminder lands after the server's own join messages. */
    static final long DELAY_TICKS = 40L;

    private final KringleCrate plugin;

    public LoginReminderListener(KringleCrate plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!plugin.getConfig().getBoolean("login-reminders", true)) {
            return;
        }
        Player player = event.getPlayer();
        if (!plugin.getParticipantManager().getParticipants().contains(player.getUniqueId().toString())) {
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                remind(player);
            }
        }, DELAY_TICKS);
    }

    void remind(Player player) {
        MessageService messages = plugin.getMessages();
        UUID id = player.getUniqueId();
        EventSchedule.Stage stage = plugin.getSchedule().stage();

        switch (stage) {
            case SIGNUP -> {
                if (plugin.getWishlistManager().getWishlist(id).isEmpty()) {
                    messages.send(player, "reminder.wishlist-empty", plugin.getSchedule().formattedRevealDate());
                } else {
                    messages.send(player, "reminder.reveal-soon", plugin.getSchedule().formattedRevealDate());
                }
            }
            case GIFTING -> {
                // Only promise a recipient if one exists (or can be generated on reveal).
                ParticipantManager participants = plugin.getParticipantManager();
                boolean paired = participants.getAssignedPlayer(id.toString()) != null;
                boolean canPair = participants.getParticipants().size() > 1 && !participants.hasAssignments();
                if (!paired && !canPair) {
                    return;
                }
                if (!plugin.getGiftManager().hasGiven(id)) {
                    messages.send(player, "reminder.send-gift", plugin.getSchedule().formattedRedemptionPeriod());
                }
            }
            case REDEMPTION -> {
                int waiting = plugin.getGiftManager().getGiftRecords(id).size();
                if (waiting > 0) {
                    messages.send(player, "reminder.gifts-waiting", waiting);
                }
                if (plugin.getGiftManager().canGiveLate(id)
                        && plugin.getParticipantManager().getAssignedPlayer(id.toString()) != null) {
                    messages.send(player, "reminder.late-gift", plugin.getSchedule().formattedRedemptionEnd());
                }
            }
            default -> {
                // UNSCHEDULED or ENDED: nothing useful to say.
            }
        }
    }
}
