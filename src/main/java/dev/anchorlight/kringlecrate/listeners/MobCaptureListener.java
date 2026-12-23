package dev.anchorlight.kringlecrate.listeners;

import dev.anchorlight.kringlecrate.KringleCrate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntitySnapshot;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;

/**
 * Mob capture: sneak + right-click a living entity with the configured capture item to turn it into
 * a spawn egg that stores the mob's full serialized state. Right-click with the egg to release it.
 *
 * <p>The egg is a normal item: it can be submitted as a gift via {@code /kc submit}, serialized by
 * {@code ItemCodec}, and redeemed through the crate menu. The PersistentDataContainer keys survive
 * all of that, so the recipient can right-click the egg to get the original mob back.
 */
public class MobCaptureListener implements Listener {

    private final KringleCrate plugin;
    private final NamespacedKey snbtKey;

    public MobCaptureListener(KringleCrate plugin) {
        this.plugin = plugin;
        this.snbtKey = new NamespacedKey(plugin, "mob-snbt");
    }

    // Leash events can fire before the interact event on some input paths (notably controllers),
    // consuming the lead before our capture handler sees it. Cancel the leash when a capture
    // would apply so the interact event still has the lead in hand.
    @EventHandler
    public void onLeash(PlayerLeashEntityEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        if (!plugin.getConfig().getBoolean("mob-capture.enabled", false)) {
            return;
        }
        Entity target = event.getEntity();
        if (!(target instanceof LivingEntity) || target instanceof Player) {
            return;
        }
        if (player.getInventory().getItemInMainHand().getType() != captureItem()) {
            return;
        }
        if (plugin.getConfig().getBoolean("mob-capture.require-sneak", true) && !player.isSneaking()) {
            return;
        }
        if (isBlacklisted(target.getType())) {
            return;
        }
        if (spawnEggFor(target.getType()) == null) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        Entity target = event.getRightClicked();

        // Temporary debug logging for controller capture issues.
        if (target instanceof LivingEntity && player.getInventory().getItemInMainHand().getType() == Material.LEAD) {
            plugin.getLogger().info("[MOB-CAPTURE-DEBUG] " + player.getName()
                    + " right-clicked " + target.getType()
                    + " | hand=" + event.getHand()
                    + " | sneaking=" + player.isSneaking()
                    + " | enabled=" + plugin.getConfig().getBoolean("mob-capture.enabled", false)
                    + " | blacklisted=" + isBlacklisted(target.getType())
                    + " | eggMat=" + spawnEggFor(target.getType()));
        }

        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!plugin.getConfig().getBoolean("mob-capture.enabled", false)) {
            return;
        }

        if (!(target instanceof LivingEntity) || target instanceof Player) {
            return;
        }

        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType() != captureItem()) {
            return;
        }

        if (plugin.getConfig().getBoolean("mob-capture.require-sneak", true) && !player.isSneaking()) {
            return;
        }

        if (isBlacklisted(target.getType())) {
            return;
        }

        Material eggMaterial = spawnEggFor(target.getType());
        if (eggMaterial == null) {
            return;
        }

        event.setCancelled(true);

        String snbt;
        try {
            snbt = target.createSnapshot().getAsString();
        } catch (Exception e) {
            plugin.getLogger().warning("[KringleCrate] Could not snapshot mob: " + e.getMessage());
            plugin.getMessages().send(player, "capture.blacklisted");
            return;
        }

        ItemStack egg = new ItemStack(eggMaterial);
        ItemMeta meta = egg.getItemMeta();
        meta.getPersistentDataContainer().set(snbtKey, PersistentDataType.STRING, snbt);

        String mobName = mobDisplayName(target);
        meta.displayName(Component.text("Captured " + mobName)
                .color(NamedTextColor.GOLD)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        meta.lore(List.of(
                Component.text("Right-click to release")
                        .color(NamedTextColor.GRAY)
                        .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)));
        egg.setItemMeta(meta);

        target.remove();

        if (held.getAmount() > 1) {
            held.setAmount(held.getAmount() - 1);
        } else {
            player.getInventory().setItemInMainHand(null);
        }

        for (ItemStack overflow : player.getInventory().addItem(egg).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), overflow);
        }

        plugin.getMessages().send(player, "capture.success", mobName);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_AIR) {
            return;
        }

        ItemStack item = event.getItem();
        if (!isCapturedMob(item)) {
            return;
        }

        event.setCancelled(true);

        String snbt = item.getItemMeta().getPersistentDataContainer()
                .get(snbtKey, PersistentDataType.STRING);
        if (snbt == null) {
            return;
        }

        Player player = event.getPlayer();
        Location spawnLocation;
        if (event.getClickedBlock() != null && event.getBlockFace() != null) {
            spawnLocation = event.getClickedBlock().getRelative(event.getBlockFace())
                    .getLocation().add(0.5, 0, 0.5);
        } else {
            spawnLocation = player.getLocation();
        }

        try {
            EntitySnapshot snapshot = Bukkit.getEntityFactory().createEntitySnapshot(snbt);
            Entity entity = snapshot.createEntity(spawnLocation);
            if (!entity.spawnAt(spawnLocation, CreatureSpawnEvent.SpawnReason.CUSTOM)) {
                plugin.getMessages().send(player, "capture.spawn-failed");
                return;
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[KringleCrate] Could not spawn captured mob: " + e.getMessage());
            plugin.getMessages().send(player, "capture.spawn-failed");
            return;
        }

        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getAmount() > 1) {
            held.setAmount(held.getAmount() - 1);
        } else {
            player.getInventory().setItemInMainHand(null);
        }

        plugin.getMessages().send(player, "capture.spawn-success");
    }

    public boolean isCapturedMob(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(snbtKey);
    }

    private boolean isBlacklisted(org.bukkit.entity.EntityType type) {
        for (String entry : plugin.getConfig().getStringList("mob-capture.blacklist")) {
            if (entry.equalsIgnoreCase(type.name())) {
                return true;
            }
        }
        return false;
    }

    private Material captureItem() {
        String name = plugin.getConfig().getString("mob-capture.capture-item", "LEAD");
        Material mat = Material.matchMaterial(name);
        return mat != null ? mat : Material.LEAD;
    }

    static Material spawnEggFor(org.bukkit.entity.EntityType type) {
        Material egg = Material.matchMaterial(type.name() + "_SPAWN_EGG");
        return egg != null && egg.isItem() ? egg : null;
    }

    static String mobDisplayName(Entity entity) {
        Component customName = entity.customName();
        String typeName = entity.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        if (customName != null) {
            String name = PlainTextComponentSerializer.plainText().serialize(customName);
            return typeName + " (" + name + ")";
        }
        return typeName;
    }
}
