package com.example.combattag;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public final class CombatTagPlugin extends JavaPlugin implements Listener {

    /** How long a player stays in combat after the last hit, in seconds. */
    private static final long COMBAT_SECONDS = 20;

    /** Player UUID -> time (ms) when their combat tag expires. */
    private final Map<UUID, Long> tagged = new HashMap<>();

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        // Runs every 10 ticks (0.5s) to update the action bar and expire tags.
        getServer().getScheduler().runTaskTimer(this, this::tick, 10L, 10L);
    }

    @Override
    public void onDisable() {
        tagged.clear();
    }

    // ---- Tagging ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;

        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;

        tag(victim);
        tag(attacker);
    }

    private Player resolveAttacker(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    private void tag(Player player) {
        tagged.put(player.getUniqueId(), System.currentTimeMillis() + COMBAT_SECONDS * 1000L);
    }

    private boolean isTagged(Player player) {
        Long expiry = tagged.get(player.getUniqueId());
        return expiry != null && expiry > System.currentTimeMillis();
    }

    // ---- Block commands while in combat ----

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isTagged(player) || player.hasPermission("combattag.bypass")) return;

        event.setCancelled(true);
        player.sendMessage(Component.text("You can't use commands while in combat!", NamedTextColor.RED));
    }

    // ---- Cleanup ----

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        tagged.remove(event.getPlayer().getUniqueId());
    }

        @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        boolean wasInCombat = isTagged(player);
        tagged.remove(player.getUniqueId());

        // Don't punish people when the server itself is shutting down
        if (wasInCombat && !getServer().isStopping() && !player.isDead()) {
            player.setHealth(0.0);
            getServer().broadcast(Component.text(
                    player.getName() + " logged out in combat and died!", NamedTextColor.RED));
        }
    }

    // ---- Action bar countdown ----

    private void tick() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = tagged.entrySet().iterator();

        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            Player player = getServer().getPlayer(entry.getKey());

            if (player == null || !player.isOnline()) {
                it.remove();
                continue;
            }

            long remainingMs = entry.getValue() - now;
            if (remainingMs <= 0) {
                it.remove();
                player.sendActionBar(Component.text("You are no longer in combat", NamedTextColor.GREEN));
                continue;
            }

            long seconds = (remainingMs + 999) / 1000; // round up so it shows 20..1
            player.sendActionBar(
                    Component.text("In combat: ", NamedTextColor.RED)
                            .append(Component.text(seconds + "s", NamedTextColor.WHITE)));
        }
    }
}
