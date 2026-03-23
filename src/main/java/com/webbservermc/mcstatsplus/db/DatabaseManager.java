package com.webbservermc.mcstatsplus.db;

import com.webbservermc.mcstatsplus.MCStatsPlus;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {
    private HikariDataSource dataSource;
    private final String prefix;
    private final MCStatsPlus plugin;

    public DatabaseManager(MCStatsPlus plugin) {
        this.plugin = plugin;
        this.prefix = plugin.getConfig().getString("mysql.table-prefix", "mcs_");
        init();
    }

    private void init() {
        if (dataSource != null && !dataSource.isClosed()) return;

        HikariConfig config = new HikariConfig();
        String host = plugin.getConfig().getString("mysql.host");
        int port = plugin.getConfig().getInt("mysql.port");
        String dbName = plugin.getConfig().getString("mysql.database");
        String user = plugin.getConfig().getString("mysql.user");
        String pass = plugin.getConfig().getString("mysql.pass");

        String url = "jdbc:mysql://" + host + ":" + port + "/" + dbName + 
                     "?createDatabaseIfNotExist=true" +
                     "&autoReconnect=true" +
                     "&useSSL=false" +
                     "&allowPublicKeyRetrieval=true";

        config.setJdbcUrl(url);
        config.setUsername(user);
        config.setPassword(pass);
        
        config.setMaximumPoolSize(10);
        config.setConnectionTimeout(5000);
        config.setLeakDetectionThreshold(60000);
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");

        try {
            this.dataSource = new HikariDataSource(config);
            createTables();
            plugin.getLogger().info("Successfully connected to MySQL database: " + dbName);
        } catch (Exception e) {
            plugin.getLogger().severe("Database connection failed! Plugin will use local JSON fallback.");
            e.printStackTrace();
        }
    }

    private void createTables() throws SQLException {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            // 1. Identity Table
            stmt.execute("CREATE TABLE IF NOT EXISTS " + prefix + "players (" +
                         "uuid VARCHAR(36) PRIMARY KEY, " +
                         "username VARCHAR(16), " +
                         "last_seen TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");

            // 2. PvP Encounter Log
            stmt.execute("CREATE TABLE IF NOT EXISTS " + prefix + "pvp_log (" +
                         "id INT AUTO_INCREMENT PRIMARY KEY, " +
                         "killer_uuid VARCHAR(36), " +
                         "victim_uuid VARCHAR(36), " +
                         "timestamp TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

            // 3. Environmental Deaths
            stmt.execute("CREATE TABLE IF NOT EXISTS " + prefix + "deaths_env (" +
                         "uuid VARCHAR(36), " +
                         "identifier VARCHAR(64), " +
                         "count BIGINT, " +
                         "PRIMARY KEY(uuid, identifier))");

            // 4. Recursive Category Tables
            String[] categories = {
                "custom", "mined", "broken", "crafted", 
                "used", "picked_up", "dropped", "killed", "killed_by"
            };

            for (String cat : categories) {
                String tableName = prefix + "stats_" + cat;
                stmt.execute("CREATE TABLE IF NOT EXISTS " + tableName + " (" +
                             "uuid VARCHAR(36), " +
                             "identifier VARCHAR(64), " +
                             "count BIGINT, " +
                             "PRIMARY KEY(uuid, identifier))");
            }
        }
    }

    public boolean isConnected() { return dataSource != null && !dataSource.isClosed(); }
    public Connection getConnection() throws SQLException {
        if (dataSource == null) throw new SQLException("HikariDataSource is null. Connection failed.");
        return dataSource.getConnection();
    }
    public String getPrefix() { return prefix; }
    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
            plugin.getLogger().info("Database connection pool closed.");
        }
    }
}