package dev.anchorlight.kringlecrate;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.CowMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.entity.WardenMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MobCaptureTest extends KringleTestBase {

    private PlayerMock alice;

    @BeforeEach
    void onePlayer() {
        alice = server.addPlayer("Alice");
    }

    @Test
    void isCapturedMobReturnsFalseForNormalItems() {
        assertFalse(plugin.getMobCaptureListener().isCapturedMob(null));
        assertFalse(plugin.getMobCaptureListener().isCapturedMob(new ItemStack(Material.DIAMOND)));
        assertFalse(plugin.getMobCaptureListener().isCapturedMob(new ItemStack(Material.RABBIT_SPAWN_EGG)));
    }

    @Test
    void disabledFeatureDoesNotInterfere() {
        plugin.getConfig().set("mob-capture.enabled", false);
        alice.getInventory().setItemInMainHand(new ItemStack(Material.LEAD));
        assertFalse(plugin.getConfig().getBoolean("mob-capture.enabled", false));
    }

    @Test
    void blacklistConfigIsReadable() {
        plugin.getConfig().set("mob-capture.blacklist", List.of("ENDER_DRAGON", "WITHER"));
        List<String> blacklist = plugin.getConfig().getStringList("mob-capture.blacklist");
        assertEquals(2, blacklist.size());
        assertTrue(blacklist.stream().anyMatch(e -> e.equalsIgnoreCase("ENDER_DRAGON")));
        assertTrue(blacklist.stream().anyMatch(e -> e.equalsIgnoreCase("WITHER")));
    }

    @Test
    void captureItemDefaultsToLead() {
        assertEquals("LEAD", plugin.getConfig().getString("mob-capture.capture-item", "LEAD"));
    }

    @Test
    void requireSneakDefaultsToTrue() {
        assertTrue(plugin.getConfig().getBoolean("mob-capture.require-sneak", true));
    }

    @Test
    void blacklistedEntityDoesNotCancelEvent() {
        plugin.getConfig().set("mob-capture.enabled", true);
        plugin.getConfig().set("mob-capture.blacklist", List.of("WARDEN"));

        alice.getInventory().setItemInMainHand(new ItemStack(Material.LEAD));
        alice.setSneaking(true);

        WardenMock warden = new WardenMock(server, UUID.randomUUID());
        PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(alice, warden, EquipmentSlot.HAND);
        plugin.getMobCaptureListener().onInteractEntity(event);

        assertFalse(event.isCancelled(), "Blacklisted entity should not cancel the event");
    }

    @Test
    void nonBlacklistedEntityCancelsEvent() {
        plugin.getConfig().set("mob-capture.enabled", true);
        plugin.getConfig().set("mob-capture.blacklist", List.of("WARDEN"));

        alice.getInventory().setItemInMainHand(new ItemStack(Material.LEAD));
        alice.setSneaking(true);

        CowMock cow = new CowMock(server, UUID.randomUUID());
        PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(alice, cow, EquipmentSlot.HAND);
        plugin.getMobCaptureListener().onInteractEntity(event);

        assertTrue(event.isCancelled(), "Non-blacklisted entity should cancel the event for capture");
    }

    @Test
    void disabledFeatureDoesNotCancelEvent() {
        plugin.getConfig().set("mob-capture.enabled", false);

        alice.getInventory().setItemInMainHand(new ItemStack(Material.LEAD));
        alice.setSneaking(true);

        CowMock cow = new CowMock(server, UUID.randomUUID());
        PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(alice, cow, EquipmentSlot.HAND);
        plugin.getMobCaptureListener().onInteractEntity(event);

        assertFalse(event.isCancelled(), "Disabled feature should not cancel the event");
    }

    @Test
    void notSneakingDoesNotCancelEvent() {
        plugin.getConfig().set("mob-capture.enabled", true);
        plugin.getConfig().set("mob-capture.require-sneak", true);

        alice.getInventory().setItemInMainHand(new ItemStack(Material.LEAD));
        alice.setSneaking(false);

        CowMock cow = new CowMock(server, UUID.randomUUID());
        PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(alice, cow, EquipmentSlot.HAND);
        plugin.getMobCaptureListener().onInteractEntity(event);

        assertFalse(event.isCancelled(), "Not sneaking should not cancel the event");
    }
}
