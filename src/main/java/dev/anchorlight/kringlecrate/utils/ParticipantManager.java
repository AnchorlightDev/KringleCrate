package dev.anchorlight.kringlecrate.utils;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.stonelib.yaml.YamlStore;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class ParticipantManager {
    private final KringleCrate plugin;

    public ParticipantManager(KringleCrate plugin) {
        this.plugin = plugin;
    }

    private YamlStore store() {
        return plugin.getGiftStore();
    }

    public List<String> getParticipants() {
        return store().getStringList("participants");
    }

    public void addParticipant(UUID playerUUID) {
        YamlStore store = store();
        List<String> participants = store.getStringList("participants");
        if (!participants.contains(playerUUID.toString())) {
            participants.add(playerUUID.toString());
            store.set("participants", participants);
            store.save();
            plugin.getLogger().info("Player " + playerUUID + " added to the Secret Santa participants list.");
        }
    }

    /**
     * The recipient's UUID string, or null when there is no assignment or the stored value is not a
     * valid UUID (a hand-edited or damaged gifts.yml). Callers parse the result with
     * {@code UUID.fromString}, so a bad value must stop here rather than throw in a command.
     */
    public String getAssignedPlayer(String playerUUID) {
        String recipient = store().getString("assignments." + playerUUID, null);
        if (recipient == null) {
            return null;
        }
        try {
            return UUID.fromString(recipient.trim()).toString();
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Ignoring invalid assignment for " + playerUUID + " in gifts.yml: '"
                    + recipient + "' is not a UUID. Fix it by hand or run /kc reset.");
            return null;
        }
    }

    /** True when gifts.yml holds an assignment entry for the player, valid or not. */
    public boolean hasAssignmentEntry(String playerUUID) {
        return store().contains("assignments." + playerUUID);
    }

    // Generate assignments once, if they do not already exist. Centralised so that any command
    // which needs a recipient (reveal, submit) produces the pairing on demand rather than it
    // being a side effect of /kc reveal alone. Must be called on the main server thread: the
    // check-then-generate is only safe because command execution is single-threaded.
    public void ensureAssignments() {
        if (!store().contains("assignments")) {
            assignParticipants();
        }
    }

    public void assignParticipants() {
        YamlStore store = store();
        List<String> participants = store.getStringList("participants");

        if (participants.size() < 2) {
            plugin.getLogger().severe("Not enough participants to assign recipients.");
            return;
        }

        // Shuffle participants and assign them Secret Santa partners (a ring, so no self-assignment).
        Collections.shuffle(participants);

        for (int i = 0; i < participants.size(); i++) {
            String giver = participants.get(i);
            String recipient = participants.get((i + 1) % participants.size());
            store.set("assignments." + giver, recipient);
        }

        store.save();
        plugin.getLogger().info("Recipients successfully assigned!");
    }
}
