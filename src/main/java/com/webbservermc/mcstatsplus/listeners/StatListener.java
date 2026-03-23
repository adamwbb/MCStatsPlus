package com.webbservermc.mcstatsplus.listeners;

import com.webbservermc.mcstatsplus.MCStatsPlus;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public class StatListener implements Listener {
    private final MCStatsPlus plugin;

    public StatListener(MCStatsPlus plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();

        // 1. Environmental Death Tracking
        EntityDamageEvent damageEvent = victim.getLastDamageCause();
        if (damageEvent != null) {
            EntityDamageEvent.DamageCause cause = damageEvent.getCause();
            
            // Log non-entity combat causes
            if (cause == EntityDamageEvent.DamageCause.FALL ||
                cause == EntityDamageEvent.DamageCause.LAVA ||
                cause == EntityDamageEvent.DamageCause.DROWNING ||
                cause == EntityDamageEvent.DamageCause.SUFFOCATION ||
                cause == EntityDamageEvent.DamageCause.FIRE ||
                cause == EntityDamageEvent.DamageCause.FIRE_TICK ||
                cause == EntityDamageEvent.DamageCause.LIGHTNING ||
                cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION || 
                cause == EntityDamageEvent.DamageCause.CONTACT ||
                cause == EntityDamageEvent.DamageCause.STARVATION ||
                cause == EntityDamageEvent.DamageCause.VOID) {

                String causeName = "env:" + cause.name().toLowerCase();

                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    if (!plugin.getDb().isConnected()) return;
                    try (Connection conn = plugin.getDb().getConnection()) {
                        String sql = "INSERT INTO " + plugin.getDb().getPrefix() + "deaths_env (uuid, identifier, count) VALUES (?, ?, 1) ON DUPLICATE KEY UPDATE count = count + 1";
                        try (PreparedStatement ps = conn.prepareStatement(sql)) {
                            ps.setString(1, victim.getUniqueId().toString());
                            ps.setString(2, causeName);
                            ps.executeUpdate();
                        }
                    } catch (SQLException e) { e.printStackTrace(); }
                });
            }
        }

        // 2. PvP Log Tracking
        Player killer = victim.getKiller();
        if (killer != null) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                if (!plugin.getDb().isConnected()) return;
                try (Connection conn = plugin.getDb().getConnection()) {
                    String sql = "INSERT INTO " + plugin.getDb().getPrefix() + "pvp_log (killer_uuid, victim_uuid) VALUES (?, ?)";
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, killer.getUniqueId().toString());
                        ps.setString(2, victim.getUniqueId().toString());
                        ps.executeUpdate();
                    }
                } catch (SQLException e) { e.printStackTrace(); }
            });
        }
    }
}