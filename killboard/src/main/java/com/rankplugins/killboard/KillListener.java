package com.rankplugins.killboard;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Works out who killed whom (players, bots, arrows, custom damage) and feeds the RankManager. */
final class KillListener implements Listener {
    private record Hit(RankManager.Fighter fighter, long time) { }

    private static final long CREDIT_MS = 15_000L;

    private final KillBoard plugin;
    private final Map<UUID, Hit> lastHit = new HashMap<>();

    KillListener(KillBoard plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        RankManager rm = plugin.ranks();
        if (rm.fighterOf(victim) == null) return; // we only care about fights between participants

        Entity damager = e.getDamager();
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) {
            damager = shooter;
        }
        RankManager.Fighter f = rm.fighterOf(damager);
        if (f == null) return;
        rm.seen(f);
        lastHit.put(victim.getUniqueId(), new Hit(f, System.currentTimeMillis()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Hit hit = lastHit.remove(dead.getUniqueId());
        RankManager rm = plugin.ranks();
        RankManager.Fighter victim = rm.fighterOf(dead);
        if (victim == null) return;

        RankManager.Fighter killer = null;
        if (hit != null && System.currentTimeMillis() - hit.time() < CREDIT_MS) {
            killer = hit.fighter();
        } else if (dead.getKiller() != null) {
            killer = rm.fighterOf(dead.getKiller());
        }
        if (killer == null) return;
        rm.handleKill(killer, victim);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        RankManager.Fighter f = plugin.ranks().fighterOf(p);
        if (f != null) plugin.ranks().seen(f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> plugin.tags().update(), 10L);
    }

    void purge() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Hit>> it = lastHit.entrySet().iterator();
        while (it.hasNext()) {
            if (now - it.next().getValue().time() > CREDIT_MS * 2) it.remove();
        }
    }
}
