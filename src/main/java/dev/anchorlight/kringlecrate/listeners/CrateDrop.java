package dev.anchorlight.kringlecrate.listeners;

import dev.anchorlight.kringlecrate.KringleCrate;
import dev.anchorlight.kringlecrate.utils.BaseManager;
import dev.anchorlight.kringlecrate.utils.GiftManager.GiftRecord;
import dev.anchorlight.stonelib.message.MessageService;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The crate that falls from the sky onto a player's base, and opens the {@link CrateMenu} when its
 * owner clicks it. It drops by itself when its owner is online and near their base.
 *
 * <p>Purely for show. The gifts stay in gifts.yml until they are unwrapped in the menu, so losing the
 * crate (a restart, a logout, an unloaded chunk) loses nothing. It is made of display entities that
 * are never saved with the world, not a real block, so it cannot be broken, looted or left behind.
 */
public class CrateDrop implements Listener {

    /** How close to their base a player must be for the crate to drop there. */
    static final int RANGE = 32;
    static final int HEIGHT = 30;
    static final int FALL_TICKS = 50;
    /** A landed crate nobody opens leaves after five minutes; /kc redeem calls it back. */
    static final int STAY_TICKS = 20 * 60 * 5;
    /** How far the ground beside the base may dip for the crate to land there. */
    private static final int MAX_DIP = 3;
    /** How often to look for players who are near their base. */
    private static final int CHECK_TICKS = 40;
    private static final int[][] BESIDE = {{2, 0}, {0, 2}, {-2, 0}, {0, -2}};

    private final KringleCrate plugin;
    private final Map<UUID, Falling> crates = new HashMap<>();
    /** Players who were near their base at the last check, with gifts to open. */
    private final Set<UUID> nearby = new HashSet<>();
    /** Players who have had their crate this visit, so an ignored one does not keep falling. */
    private final Set<UUID> dropped = new HashSet<>();
    /** Players whose last crate vanished before landing, so /kc redeem opens the menu instead. */
    private final Set<UUID> blocked = new HashSet<>();

    public CrateDrop(KringleCrate plugin) {
        this.plugin = plugin;
    }

    /** Starts looking for players to drop crates for. */
    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::dropForNearby, CHECK_TICKS, CHECK_TICKS);
    }

    /**
     * Drops a crate for everyone near their base with gifts to open, once per visit. They must be there
     * for two checks in a row, so someone logging in has a moment to load the world and see it fall.
     */
    private void dropForNearby() {
        if (!plugin.getSchedule().isInRedemptionPeriod() || !plugin.getConfig().getBoolean("crate.drop", true)) {
            nearby.clear();
            dropped.clear();
            blocked.clear();
            return;
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            if (player.isDead() || !isNear(player, plugin.getBaseManager().getSpot(id)) || !hasCrateToOpen(player)) {
                endVisit(id);
            } else if (!nearby.add(id) && dropped.add(id) && !crates.containsKey(id)) {
                drop(player);
            }
        }
    }

    private void endVisit(UUID id) {
        nearby.remove(id);
        dropped.remove(id);
        blocked.remove(id);
    }

    private static boolean isNear(Player player, Location base) {
        return base != null && base.getWorld().equals(player.getWorld())
                && base.distanceSquared(player.getLocation()) <= RANGE * RANGE;
    }

    private boolean hasCrateToOpen(Player player) {
        return plugin.getSchedule().isInRedemptionPeriod()
                && plugin.getConfig().getBoolean("crate-menu", true)
                && player.hasPermission("kringlecrate.redeem")
                && plugin.getGiftManager().hasGifts(player.getUniqueId());
    }

    /** Called after a player sets their base: brings their crate there if they have gifts to open. */
    public void baseMoved(Player player) {
        if (!hasCrateToOpen(player)) {
            return;
        }
        remove(player.getUniqueId());
        blocked.remove(player.getUniqueId());
        drop(player);
    }

    /**
     * Drops the player's crate at their base. The caller has checked that they have gifts to open.
     *
     * @return false when the menu should simply open instead: drops are off, they are not at their
     *         base, it can no longer see the sky, their crate has already landed, or the last one
     *         never made it down
     */
    public boolean drop(Player player) {
        MessageService messages = plugin.getMessages();
        UUID owner = player.getUniqueId();
        if (!plugin.getConfig().getBoolean("crate.drop", true)) {
            return false;
        }

        Falling current = crates.get(owner);
        if (current != null) {
            if (!current.landed()) {
                messages.send(player, "crate.falling");
                return true;
            }
            return false;
        }

        if (blocked.remove(owner)) {
            return false;
        }

        Location base = plugin.getBaseManager().getSpot(owner);
        if (!isNear(player, base)) {
            return false;
        }
        if (!BaseManager.seesSky(base)) {
            messages.send(player, "crate.no-sky");
            return false;
        }

        Falling crate = new Falling(owner, landingSpot(base, player));
        crates.put(owner, crate);
        dropped.add(owner);
        crate.runTaskTimer(plugin, 1L, 1L);
        messages.send(player, "crate.falling");
        return true;
    }

    /** The base itself, or open ground just beside it when the player is standing there. */
    private static Location landingSpot(Location base, Player player) {
        Location at = onGround(base);
        if (Math.abs(player.getX() - at.getX()) >= 1.5 || Math.abs(player.getZ() - at.getZ()) >= 1.5) {
            return at;
        }
        for (int[] offset : BESIDE) {
            Location beside = base.clone().add(offset[0], 0, offset[1]);
            Location ground = onGround(beside);
            if (BaseManager.seesSky(beside) && ground.getY() >= base.getY() - MAX_DIP) {
                return ground;
            }
        }
        return at;
    }

    /** The middle of the block on top of the highest one in this column. */
    private static Location onGround(Location at) {
        World world = at.getWorld();
        int top = world.getHighestBlockYAt(at.getBlockX(), at.getBlockZ(), HeightMap.MOTION_BLOCKING);
        int y = top < world.getMinHeight() ? at.getBlockY() : top + 1;
        return new Location(world, at.getBlockX() + 0.5, y, at.getBlockZ() + 0.5);
    }

    /** Takes the player's crate away, if they have one. Their gifts are not touched. */
    public void remove(UUID owner) {
        Falling crate = crates.remove(owner);
        if (crate != null) {
            crate.discard();
        }
    }

    public void removeAll() {
        new ArrayList<>(crates.keySet()).forEach(this::remove);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        remove(id);
        endVisit(id);
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction clicked)) {
            return;
        }
        for (Falling crate : crates.values()) {
            if (clicked.equals(crate.hitbox)) {
                event.setCancelled(true);
                if (event.getHand() == EquipmentSlot.HAND) { // fires once per hand
                    open(event.getPlayer(), crate.owner);
                }
                return;
            }
        }
    }

    private void open(Player player, UUID owner) {
        MessageService messages = plugin.getMessages();
        if (!player.getUniqueId().equals(owner)) {
            messages.send(player, "crate.not-yours");
            return;
        }
        if (!plugin.getSchedule().isInRedemptionPeriod()) {
            messages.send(player, "redeem.outside-period", plugin.getSchedule().formattedRedemptionPeriod());
            remove(owner);
            return;
        }
        List<GiftRecord> gifts = plugin.getGiftManager().getGiftRecords(owner);
        if (gifts.isEmpty()) {
            messages.send(player, "redeem.no-gifts");
            remove(owner);
            return;
        }
        if (effects()) {
            player.playSound(player.getLocation(), Sound.BLOCK_BARREL_OPEN, 1f, 1f);
        }
        plugin.getCrateMenu().open(player, gifts);
    }

    private boolean effects() {
        return plugin.getConfig().getBoolean("crate.effects", true);
    }

    private Material crateBlock() {
        Material material = Material.matchMaterial(plugin.getConfig().getString("crate.drop-block", "BARREL"));
        return material == null || !material.isBlock() || material.isAir() ? Material.BARREL : material;
    }

    /** One crate, from appearing in the sky until it is removed. Ticks once per server tick. */
    private final class Falling extends BukkitRunnable {
        private final UUID owner;
        private final Location landing;
        private final World world;
        private final BlockDisplay display;
        /** What the owner clicks. Null until the crate has landed. */
        private Interaction hitbox;
        private int age;

        private Falling(UUID owner, Location landing) {
            this.owner = owner;
            this.landing = landing;
            this.world = landing.getWorld();
            this.display = world.spawn(at(0), BlockDisplay.class, crate -> {
                crate.setPersistent(false);
                crate.setBlock(crateBlock().createBlockData());
                crate.setTeleportDuration(1);
                // Centred on the entity, so it spins on the spot and lands squarely on its block.
                crate.setTransformation(new Transformation(new Vector3f(-0.5f, 0f, -0.5f), new Quaternionf(),
                        new Vector3f(1f, 1f, 1f), new Quaternionf()));
            });
            if (effects()) {
                world.playSound(landing, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 0.7f);
            }
        }

        private boolean landed() {
            return hitbox != null;
        }

        /** Where the crate is after {@code tick} ticks: speeding up as it falls, spinning twice. */
        private Location at(int tick) {
            double done = Math.min(1.0, (double) tick / FALL_TICKS);
            Location at = landing.clone().add(0, HEIGHT * (1 - done * done), 0);
            at.setYaw((float) (done * 720 % 360));
            return at;
        }

        @Override
        public void run() {
            age++;
            if (age > FALL_TICKS + STAY_TICKS || !display.isValid()) {
                boolean lost = !landed();
                remove(owner);
                if (lost) {
                    // Another plugin refused or removed it, or the chunk unloaded.
                    blocked.add(owner);
                    Player player = plugin.getServer().getPlayer(owner);
                    if (player != null) {
                        plugin.getMessages().send(player, "crate.lost");
                    }
                }
                return;
            }
            if (!landed()) {
                Location at = at(age);
                display.teleport(at);
                if (effects()) {
                    world.spawnParticle(Particle.FIREWORK, at.add(0, 1, 0), 3, 0.2, 0.2, 0.2, 0.02);
                }
                if (age >= FALL_TICKS) {
                    land();
                }
            } else if (age % 20 == 0 && effects()) {
                world.spawnParticle(Particle.HAPPY_VILLAGER, landing.clone().add(0, 0.7, 0), 4, 0.5, 0.4, 0.5);
            }
        }

        private void land() {
            hitbox = world.spawn(landing, Interaction.class, box -> {
                box.setPersistent(false);
                box.setInteractionWidth(1.1f);
                box.setInteractionHeight(1.1f);
                box.setResponsive(true);
            });
            if (effects()) {
                world.playSound(landing, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.3f);
                world.playSound(landing, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
                world.spawnParticle(Particle.CLOUD, landing, 40, 0.6, 0.1, 0.6, 0.08);
                world.spawnParticle(Particle.FIREWORK, landing.clone().add(0, 0.5, 0), 40, 0.4, 0.4, 0.4, 0.12);
            }
            Player player = plugin.getServer().getPlayer(owner);
            if (player != null) {
                plugin.getMessages().send(player, "crate.landed");
            }
        }

        private void discard() {
            cancel();
            display.remove();
            if (hitbox != null) {
                hitbox.remove();
            }
        }
    }
}
