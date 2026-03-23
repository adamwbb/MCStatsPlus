package com.webbservermc.mcstatsplus.db;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.webbservermc.mcstatsplus.MCStatsPlus;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

public class FlatFileManager {
    private final MCStatsPlus plugin;
    private final Gson gson = new Gson();

    public FlatFileManager(MCStatsPlus plugin) {
        this.plugin = plugin;
    }

    public void cacheSnapshot(Player p) {
        JsonObject snapshot = new JsonObject();
        snapshot.addProperty("uuid", p.getUniqueId().toString());
        snapshot.addProperty("name", p.getName());
        snapshot.addProperty("playtime", p.getStatistic(Statistic.PLAY_ONE_MINUTE));

        File cacheDir = new File(plugin.getDataFolder(), "cache");
        if (!cacheDir.exists()) cacheDir.mkdirs();

        File playerFile = new File(cacheDir, p.getUniqueId() + ".json");
        try (FileWriter writer = new FileWriter(playerFile)) {
            gson.toJson(snapshot, writer);
        } catch (IOException e) { e.printStackTrace(); }
    }
}