package com.webbservermc.mcstatsplus;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonElement;
import com.webbservermc.mcstatsplus.commands.CommandHandler;
import com.webbservermc.mcstatsplus.db.DatabaseManager;
import com.webbservermc.mcstatsplus.db.FlatFileManager;
import com.webbservermc.mcstatsplus.listeners.StatListener;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.FileReader;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class MCStatsPlus extends JavaPlugin {
    private DatabaseManager db;
    private FlatFileManager flatFile;
    private Economy econ = null;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.db = new DatabaseManager(this);
        this.flatFile = new FlatFileManager(this);

        if (!setupEconomy()) {
            getLogger().info("Vault not found. Economy tracking will be disabled.");
        } else {
            getLogger().info("Vault hooked successfully! Economy tracking enabled.");
        }

        getCommand("mcstats").setExecutor(new CommandHandler(this, db));
        getServer().getPluginManager().registerEvents(new StatListener(this), this);

        // Sync Task (Every 5 minutes by default)
        int intervalTicks = getConfig().getInt("save-interval", 5) * 1200;
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            Bukkit.getOnlinePlayers().forEach(this::syncPlayer);
        }, 200L, intervalTicks);
    }

    @Override
    public void onDisable() {
        Bukkit.getOnlinePlayers().forEach(this::syncPlayer);
        if (db != null) db.close();
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }
        econ = rsp.getProvider();
        return econ != null;
    }

    public void syncPlayer(Player p) {
        if (!db.isConnected()) {
            if (getConfig().getBoolean("mysql.use-local-fallback")) flatFile.cacheSnapshot(p);
            return;
        }

        String uuid = p.getUniqueId().toString();
        String pr = db.getPrefix();

        try (Connection conn = db.getConnection()) {
            // Identity
            try (PreparedStatement ps = conn.prepareStatement("INSERT INTO " + pr + "players (uuid, username) VALUES (?, ?) ON DUPLICATE KEY UPDATE username=?")) {
                ps.setString(1, uuid); ps.setString(2, p.getName()); ps.setString(3, p.getName());
                ps.executeUpdate();
            }

            // Sync Vault Economy Balance
            if (econ != null) {
                long balance = (long) econ.getBalance(p);
                String sqlEcon = "INSERT INTO " + pr + "stats_custom (uuid, identifier, count) VALUES (?, 'vault:balance', ?) ON DUPLICATE KEY UPDATE count = ?";
                try (PreparedStatement psEcon = conn.prepareStatement(sqlEcon)) {
                    psEcon.setString(1, uuid);
                    psEcon.setLong(2, balance);
                    psEcon.setLong(3, balance);
                    psEcon.executeUpdate();
                }
            }

            // Sync all categories in batches
            syncBatch(p, conn, pr + "stats_custom", Statistic.Type.UNTYPED, null);
            syncBatch(p, conn, pr + "stats_mined", Statistic.Type.BLOCK, Statistic.MINE_BLOCK);
            syncBatch(p, conn, pr + "stats_broken", Statistic.Type.ITEM, Statistic.BREAK_ITEM);
            syncBatch(p, conn, pr + "stats_crafted", Statistic.Type.ITEM, Statistic.CRAFT_ITEM);
            syncBatch(p, conn, pr + "stats_used", Statistic.Type.ITEM, Statistic.USE_ITEM);
            syncBatch(p, conn, pr + "stats_picked_up", Statistic.Type.ITEM, Statistic.PICKUP);
            syncBatch(p, conn, pr + "stats_dropped", Statistic.Type.ITEM, Statistic.DROP);
            syncBatch(p, conn, pr + "stats_killed", Statistic.Type.ENTITY, Statistic.KILL_ENTITY);
            syncBatch(p, conn, pr + "stats_killed_by", Statistic.Type.ENTITY, Statistic.ENTITY_KILLED_BY);

        } catch (SQLException e) { e.printStackTrace(); }
    }

    private void syncBatch(Player p, Connection conn, String table, Statistic.Type type, Statistic base) throws SQLException {
        String uuid = p.getUniqueId().toString();
        String sql = "INSERT INTO " + table + " (uuid, identifier, count) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE count = ?";
        
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (type == Statistic.Type.UNTYPED) {
                for (Statistic s : Statistic.values()) {
                    if (s.getType() == Statistic.Type.UNTYPED) {
                        String identifier = s.getKey().toString();
                        ps.setString(1, uuid); ps.setString(2, identifier); ps.setLong(3, p.getStatistic(s)); ps.setLong(4, p.getStatistic(s));
                        ps.addBatch();
                    }
                }
            } else if (type == Statistic.Type.BLOCK || type == Statistic.Type.ITEM) {
                for (Material mat : Material.values()) {
                    try {
                        int val = p.getStatistic(base, mat);
                        if (val > 0) {
                            String identifier = mat.getKey().toString();
                            ps.setString(1, uuid); ps.setString(2, identifier); ps.setLong(3, val); ps.setLong(4, val);
                            ps.addBatch();
                        }
                    } catch (Exception ignored) {}
                }
            } else if (type == Statistic.Type.ENTITY) {
                for (EntityType et : EntityType.values()) {
                    try {
                        int val = p.getStatistic(base, et);
                        if (val > 0) {
                            String identifier = et.getKey().toString();
                            ps.setString(1, uuid); ps.setString(2, identifier); ps.setLong(3, val); ps.setLong(4, val);
                            ps.addBatch();
                        }
                    } catch (Exception ignored) {}
                }
            }
            ps.executeBatch();
        }
    }

    public void runBulkSync(CommandSender sender) {
        if (!db.isConnected()) {
            sender.sendMessage(ChatColor.RED + "Cannot bulk sync: Database is offline.");
            return;
        }

        sender.sendMessage(ChatColor.YELLOW + "Starting background bulk sync of all offline player stats. This may take a moment...");

        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            File worldFolder = Bukkit.getWorlds().get(0).getWorldFolder();
            File statsFolder = new File(worldFolder, "stats");

            if (!statsFolder.exists() || !statsFolder.isDirectory()) {
                sender.sendMessage(ChatColor.RED + "Stats folder not found in world directory.");
                return;
            }

            File[] statFiles = statsFolder.listFiles((dir, name) -> name.endsWith(".json"));
            if (statFiles == null || statFiles.length == 0) {
                sender.sendMessage(ChatColor.RED + "No stat files found.");
                return;
            }

            int processedCount = 0;
            String pr = db.getPrefix();

            Map<String, String> categoryMap = new HashMap<>();
            categoryMap.put("minecraft:custom", "stats_custom");
            categoryMap.put("minecraft:mined", "stats_mined");
            categoryMap.put("minecraft:broken", "stats_broken");
            categoryMap.put("minecraft:crafted", "stats_crafted");
            categoryMap.put("minecraft:used", "stats_used");
            categoryMap.put("minecraft:picked_up", "stats_picked_up");
            categoryMap.put("minecraft:dropped", "stats_dropped");
            categoryMap.put("minecraft:killed", "stats_killed");
            categoryMap.put("minecraft:killed_by", "stats_killed_by");

            try (Connection conn = db.getConnection()) {
                Map<String, PreparedStatement> statements = new HashMap<>();
                for (String suffix : categoryMap.values()) {
                    String sql = "INSERT INTO " + pr + suffix + " (uuid, identifier, count) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE count = ?";
                    statements.put(suffix, conn.prepareStatement(sql));
                }
                
                PreparedStatement playerStmt = conn.prepareStatement("INSERT IGNORE INTO " + pr + "players (uuid, username) VALUES (?, ?)");

                for (File file : statFiles) {
                    try {
                        String fileName = file.getName();
                        String uuidString = fileName.substring(0, fileName.length() - 5);
                        UUID uuid = UUID.fromString(uuidString);
                        
                        String username = Bukkit.getOfflinePlayer(uuid).getName();
                        if (username == null) username = "Unknown";

                        playerStmt.setString(1, uuid.toString());
                        playerStmt.setString(2, username);
                        playerStmt.addBatch();

                        FileReader reader = new FileReader(file);
                        JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                        reader.close();

                        if (root.has("stats")) {
                            JsonObject statsObj = root.getAsJsonObject("stats");
                            for (Map.Entry<String, JsonElement> catEntry : statsObj.entrySet()) {
                                String catKey = catEntry.getKey();
                                String tableName = categoryMap.get(catKey);
                                
                                if (tableName != null) {
                                    PreparedStatement ps = statements.get(tableName);
                                    JsonObject items = catEntry.getValue().getAsJsonObject();
                                    
                                    for (Map.Entry<String, JsonElement> itemEntry : items.entrySet()) {
                                        ps.setString(1, uuid.toString());
                                        ps.setString(2, itemEntry.getKey());
                                        ps.setLong(3, itemEntry.getValue().getAsLong());
                                        ps.setLong(4, itemEntry.getValue().getAsLong());
                                        ps.addBatch();
                                    }
                                }
                            }
                        }

                        processedCount++;
                        
                        if (processedCount % 50 == 0) {
                            playerStmt.executeBatch();
                            for (PreparedStatement ps : statements.values()) ps.executeBatch();
                            getLogger().info("Bulk Sync: Processed " + processedCount + " / " + statFiles.length + " player files...");
                        }

                    } catch (Exception e) {
                        getLogger().warning("Failed to parse stat file: " + file.getName());
                    }
                }

                playerStmt.executeBatch();
                for (PreparedStatement ps : statements.values()) ps.executeBatch();
                
                playerStmt.close();
                for (PreparedStatement ps : statements.values()) ps.close();

            } catch (SQLException e) {
                e.printStackTrace();
            }

            int finalCount = processedCount;
            Bukkit.getScheduler().runTask(this, () -> {
                sender.sendMessage(ChatColor.GREEN + "Bulk sync complete! Successfully imported data for " + finalCount + " offline players.");
            });
        });
    }

    public DatabaseManager getDb() { return db; }
}