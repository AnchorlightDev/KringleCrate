package dev.anchorlight.kringlecrate;

import dev.anchorlight.kringlecrate.listeners.CrateMenu;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrateDropTest extends KringleTestBase {

    private static final int FALL_TICKS = 50;
    /** Long enough for two checks in a row, whenever the first one falls. */
    private static final int CHECKS = 80;

    private PlayerMock bob;
    private Location base;

    @BeforeEach
    void bobIsHomeWithAGiftWaiting() {
        bob = server.addPlayer("Bob");
        joinAll(Phase.SIGNUP, bob);
        base = new Location(bob.getWorld(), 100, 5, 100);
        bob.setLocation(base.clone().add(0.5, 0, 0.5));
        bob.performCommand("kc base here");
        plugin.getGiftManager().saveGiftSubmission(bob.getUniqueId().toString(), "Alice", new ItemStack(Material.DIAMOND));
        phase(Phase.REDEMPTION);
        drain(bob);
    }

    private <T extends Entity> Collection<T> entities(Class<T> type) {
        return base.getWorld().getEntitiesByClass(type);
    }

    private BlockDisplay crate() {
        assertEquals(1, entities(BlockDisplay.class).size());
        return entities(BlockDisplay.class).iterator().next();
    }

    private void assertNoCrate() {
        assertTrue(entities(BlockDisplay.class).isEmpty());
        assertTrue(entities(Interaction.class).isEmpty());
    }

    private void redeemAndLand() {
        bob.performCommand("kc redeem");
        server.getScheduler().performTicks(FALL_TICKS);
    }

    private void click(PlayerMock player) {
        assertEquals(1, entities(Interaction.class).size());
        server.getPluginManager().callEvent(new PlayerInteractEntityEvent(
                player, entities(Interaction.class).iterator().next(), EquipmentSlot.HAND));
    }

    @Test
    void crateFallsLandsBesideThePlayerAndOpens() {
        bob.performCommand("kc redeem");
        assertTrue(drain(bob).contains("Look up!"));
        assertNull(CrateMenu.openCrate(bob), "the menu waits for the crate");
        BlockDisplay crate = crate();
        assertFalse(crate.isPersistent(), "never saved with the world");
        double start = crate.getLocation().getY();

        server.getScheduler().performTicks(FALL_TICKS / 2);
        double middle = crate.getLocation().getY();
        assertTrue(middle < start);
        assertTrue(entities(Interaction.class).isEmpty(), "cannot be opened in the air");

        server.getScheduler().performTicks(FALL_TICKS / 2);
        assertTrue(crate.getLocation().getY() < middle);
        assertTrue(drain(bob).contains("Your crate has landed"));
        assertEquals(102.5, crate.getLocation().getX(), 0.001, "beside the player, not on them");
        assertEquals(1, plugin.getGiftManager().getGiftRecords(bob.getUniqueId()).size(), "landing hands nothing out");

        click(bob);
        assertNotNull(CrateMenu.openCrate(bob));
        bob.simulateInventoryClick(bob.getOpenInventory(), ClickType.LEFT, 0);
        assertTrue(bob.getInventory().contains(Material.DIAMOND));
        assertNoCrate();
    }

    @Test
    void redeemAgainWaitsInTheAirAndOpensOnTheGround() {
        bob.performCommand("kc redeem");
        bob.performCommand("kc redeem");
        assertNull(CrateMenu.openCrate(bob));
        crate();
        server.getScheduler().performTicks(FALL_TICKS);
        bob.performCommand("kc redeem");
        assertNotNull(CrateMenu.openCrate(bob));
    }

    @Test
    void othersCannotOpenIt() {
        redeemAndLand();
        PlayerMock eve = server.addPlayer("Eve");
        click(eve);
        assertTrue(drain(eve).contains("belongs to someone else"));
        assertNull(CrateMenu.openCrate(eve));
    }

    @Test
    void aRoofBuiltLaterOpensTheMenuInstead() {
        base.clone().add(0, 5, 0).getBlock().setType(Material.STONE);
        bob.performCommand("kc redeem");
        assertTrue(drain(bob).contains("can no longer see the sky"));
        assertNotNull(CrateMenu.openCrate(bob));
        assertNoCrate();
    }

    @Test
    void awayFromBaseOrSwitchedOffOpensTheMenu() {
        bob.setLocation(base.clone().add(40, 0, 0));
        bob.performCommand("kc redeem");
        assertNotNull(CrateMenu.openCrate(bob));
        assertNoCrate();

        bob.closeInventory();
        bob.setLocation(base);
        plugin.getConfig().set("crate.drop", false);
        bob.performCommand("kc redeem");
        assertNotNull(CrateMenu.openCrate(bob));
        assertNoCrate();
    }

    @Test
    void settingABaseDropsTheCrateOnlyWhenGiftsCanBeOpened() {
        bob.performCommand("kc base here");
        crate();
        plugin.getCrateDrop().removeAll();

        phase(Phase.REVEAL);
        bob.performCommand("kc base here");
        assertNoCrate();

        phase(Phase.REDEMPTION);
        plugin.getGiftManager().clearRedeemed(bob.getUniqueId());
        bob.performCommand("kc base here");
        assertNoCrate();
    }

    @Test
    void itDropsByItselfWhenTheOwnerComesNear() {
        bob.setLocation(base.clone().add(40, 0, 0));
        server.getScheduler().performTicks(CHECKS);
        assertNoCrate();

        bob.setLocation(base.clone().add(20, 0, 0));
        server.getScheduler().performTicks(CHECKS);
        crate();
        assertTrue(drain(bob).contains("Look up!"));
    }

    @Test
    void itDoesNotDropByItselfWithoutGiftsOrOutsideRedemptionOrSwitchedOff() {
        phase(Phase.REVEAL);
        server.getScheduler().performTicks(CHECKS);
        assertNoCrate();

        phase(Phase.REDEMPTION);
        plugin.getConfig().set("crate.drop", false);
        server.getScheduler().performTicks(CHECKS);
        assertNoCrate();

        plugin.getConfig().set("crate.drop", true);
        plugin.getGiftManager().clearRedeemed(bob.getUniqueId());
        server.getScheduler().performTicks(CHECKS);
        assertNoCrate();

        // A late gift arriving while they are home brings a crate too.
        plugin.getGiftManager().saveGiftSubmission(bob.getUniqueId().toString(), "Alice", new ItemStack(Material.DIAMOND));
        server.getScheduler().performTicks(CHECKS);
        crate();
    }

    @Test
    void anIgnoredCrateOnlyDropsAgainOnTheNextVisit() {
        server.getScheduler().performTicks(CHECKS + FALL_TICKS + 20 * 60 * 5);
        assertNoCrate();
        server.getScheduler().performTicks(CHECKS);
        assertNoCrate();

        bob.setLocation(base.clone().add(40, 0, 0));
        server.getScheduler().performTicks(CHECKS);
        bob.setLocation(base);
        server.getScheduler().performTicks(CHECKS);
        crate();
    }

    @Test
    void aRoofIsMentionedOncePerVisitWithoutDropping() {
        base.clone().add(0, 5, 0).getBlock().setType(Material.STONE);
        server.getScheduler().performTicks(CHECKS);
        assertTrue(drain(bob).contains("can no longer see the sky"));
        server.getScheduler().performTicks(CHECKS);
        assertEquals("", drain(bob));
        assertNoCrate();
    }

    /** Warnings and errors the plugin logs from now on. */
    private List<String> problems() {
        List<String> problems = new ArrayList<>();
        plugin.getLogger().addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    problems.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return problems;
    }

    @Test
    void aCrateRemovedInTheAirLetsRedeemOpenTheMenu() {
        bob.performCommand("kc redeem");
        crate().remove();
        server.getScheduler().performTicks(2);
        assertTrue(drain(bob).contains("could not land here"));
        assertNoCrate();

        bob.performCommand("kc redeem");
        assertNotNull(CrateMenu.openCrate(bob));
        assertNoCrate();
    }

    @Test
    void aBadDateOrTimezoneIsNotLoggedOnEveryCheck() {
        List<String> problems = problems();
        plugin.getConfig().set("event-timezone", "Not/AZone");
        server.getScheduler().performTicks(CHECKS * 10);
        assertEquals(2, problems.size(), "once for each of the two date ranges: " + problems);

        problems.clear();
        plugin.getConfig().set("event-timezone", "UTC");
        plugin.getConfig().set("redemption-end", "someday");
        server.getScheduler().performTicks(CHECKS * 10);
        assertEquals(1, problems.size(), problems.toString());
    }

    @Test
    void aDamagedGiftIsNotLoggedOnEveryCheck() {
        plugin.getGiftStore().set("gifts." + bob.getUniqueId(), List.of(Map.of("type", "ITEM", "item", "damaged")));
        List<String> problems = problems();
        server.getScheduler().performTicks(CHECKS * 10);
        assertEquals(List.of(), problems);
        assertNoCrate();
    }

    @Test
    void aDamagedGiftDoesNotBlockTheOthers() {
        String path = "gifts." + bob.getUniqueId();
        List<Object> gifts = new ArrayList<>(plugin.getGiftStore().raw().getList(path));
        gifts.addFirst(Map.of("type", "ITEM", "item", "damaged"));
        plugin.getGiftStore().set(path, gifts);

        server.getScheduler().performTicks(CHECKS);
        crate();
        assertEquals(1, plugin.getGiftManager().pendingCounts().get(bob.getUniqueId()));
        bob.performCommand("kc redeem all");
        assertTrue(bob.getInventory().contains(Material.DIAMOND));
        assertEquals(1, plugin.getGiftStore().raw().getList(path).size(), "the damaged one is kept for an admin");
    }

    @Test
    void resetTakesCratesAway() {
        redeemAndLand();
        bob.setOp(true);
        bob.performCommand("kc reset confirm");
        assertNoCrate();
    }

    @Test
    void redeemAllTakesALandedCrateAway() {
        redeemAndLand();
        bob.performCommand("kc redeem all");
        assertNoCrate();
    }

    @Test
    void itLeavesOnQuitAndWhenIgnoredButKeepsTheGift() {
        redeemAndLand();
        server.getPluginManager().callEvent(new PlayerQuitEvent(bob, net.kyori.adventure.text.Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertNoCrate();

        redeemAndLand();
        crate();
        server.getScheduler().performTicks(20 * 60 * 5 + 1);
        assertNoCrate();
        assertEquals(1, plugin.getGiftManager().getGiftRecords(bob.getUniqueId()).size());
    }

    @Test
    void anUnknownDropBlockFallsBackToABarrel() {
        plugin.getConfig().set("crate.drop-block", "NOT_A_BLOCK");
        bob.performCommand("kc redeem");
        assertEquals(Material.BARREL, crate().getBlock().getMaterial());
    }
}
