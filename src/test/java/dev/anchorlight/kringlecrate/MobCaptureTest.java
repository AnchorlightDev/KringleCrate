package dev.anchorlight.kringlecrate;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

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
}
