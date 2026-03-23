package com.webbservermc.mcstatsplus.commands;

import com.webbservermc.mcstatsplus.MCStatsPlus;
import com.webbservermc.mcstatsplus.db.DatabaseManager;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;

public class CommandHandler implements CommandExecutor {
    private final MCStatsPlus plugin;
    private final DatabaseManager db;

    public CommandHandler(MCStatsPlus plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();

        // Admin Commands
        if (sub.equals("status") || sub.equals("sync") || sub.equals("syncall") || sub.equals("reload")) {
            if (!sender.hasPermission("mcstats.admin")) {
                sender.sendMessage(ChatColor.RED + "You don't have permission for admin commands.");
                return true;
            }
            handleAdmin(sender, sub);
            return true;
        }

        // Player Personal Stats
        if (sub.equals("me")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("Only players can use /mcstats me");
                return true;
            }
            handleMe(p, args);
            return true;
        }

        sendHelp(sender);
        return true;
    }

    private void handleAdmin(CommandSender s, String cmd) {
        switch (cmd) {
            case "status":
                s.sendMessage(ChatColor.GOLD + "[MCStatsPlus] Database: " + (db.isConnected() ? ChatColor.GREEN + "ONLINE" : ChatColor.RED + "OFFLINE"));
                break;
            case "sync":
                s.sendMessage(ChatColor.YELLOW + "Syncing all currently online players to database...");
                plugin.getServer().getOnlinePlayers().forEach(plugin::syncPlayer);
                s.sendMessage(ChatColor.GREEN + "Online player sync complete.");
                break;
            case "syncall":
                plugin.runBulkSync(s);
                break;
            case "reload":
                plugin.reloadConfig();
                s.sendMessage(ChatColor.GREEN + "Configuration reloaded!");
                break;
        }
    }

    private void handleMe(Player p, String[] args) {
        if (args.length == 1) {
            p.sendMessage(ChatColor.GOLD + "=== Your Summary ===");
            int playTime = p.getStatistic(Statistic.PLAY_ONE_MINUTE);
            p.sendMessage(ChatColor.YELLOW + "Time Played: " + ChatColor.WHITE + formatTicks(playTime));
            p.sendMessage(ChatColor.YELLOW + "Total Jumps: " + ChatColor.WHITE + p.getStatistic(Statistic.JUMP));
            p.sendMessage(ChatColor.YELLOW + "Distance: " + ChatColor.WHITE + formatDist(p.getStatistic(Statistic.WALK_ONE_CM)));
            p.sendMessage(ChatColor.GRAY + "Use /mcstats me <mined|mobs|used|picked|dropped> for more.");
            return;
        }

        String category = args[1].toLowerCase();
        p.sendMessage(ChatColor.GOLD + "=== Top Stats: " + category.toUpperCase() + " ===");

        switch (category) {
            case "mined":
                displayStatMap(p, Statistic.MINE_BLOCK, Material.values());
                break;
            case "used":
                displayStatMap(p, Statistic.USE_ITEM, Material.values());
                break;
            case "picked":
                displayStatMap(p, Statistic.PICKUP, Material.values());
                break;
            case "dropped":
                displayStatMap(p, Statistic.DROP, Material.values());
                break;
            case "mobs":
                displayEntityStatMap(p, Statistic.KILL_ENTITY, EntityType.values());
                break;
            default:
                p.sendMessage(ChatColor.RED + "Unknown category. Try: mined, used, picked, dropped, mobs");
        }
    }

    private void displayStatMap(Player p, Statistic stat, Material[] values) {
        Map<String, Integer> data = new TreeMap<>();
        for (Material m : values) {
            try {
                int val = p.getStatistic(stat, m);
                if (val > 0) data.put(m.getKey().getKey(), val); 
            } catch (Exception ignored) {}
        }
        printTop(p, data);
    }

    private void displayEntityStatMap(Player p, Statistic stat, EntityType[] values) {
        Map<String, Integer> data = new TreeMap<>();
        for (EntityType e : values) {
            try {
                int val = p.getStatistic(stat, e);
                if (val > 0) data.put(e.getKey().getKey(), val);
            } catch (Exception ignored) {}
        }
        printTop(p, data);
    }

    private void printTop(Player p, Map<String, Integer> data) {
        if (data.isEmpty()) {
            p.sendMessage(ChatColor.RED + "No data found for this category.");
            return;
        }
        data.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                .limit(10)
                .forEach(e -> p.sendMessage(ChatColor.GRAY + e.getKey().replace('_', ' ') + ": " + ChatColor.WHITE + e.getValue()));
    }

    private String formatTicks(int ticks) {
        int seconds = ticks / 20;
        return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
    }

    private String formatDist(int cm) {
        return String.format("%.2f km", cm / 100000.0);
    }

    private void sendHelp(CommandSender s) {
        s.sendMessage(ChatColor.GOLD + "MCStatsPlus Help:");
        s.sendMessage(ChatColor.WHITE + "/mcstats me [category]");
        if (s.hasPermission("mcstats.admin")) {
            s.sendMessage(ChatColor.RED + "/mcstats <status|sync|syncall|reload>");
        }
    }
}