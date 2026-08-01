package com.logparser.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * DatabaseManager - Handles SQLite database operations for log storage and retrieval.
 * Implements singleton pattern with connection pooling capabilities.
 */
public class DatabaseManager {
    
    private static final String DEFAULT_DB_PATH = "logs.db";
    private static final DateTimeFormatter TIMESTAMP_FORMATTER = 
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    
    // Singleton instance and initialization flag
    private static volatile DatabaseManager instance;
    private boolean initialized = false;
    
    // Connection pool (simplified for SQLite)
    private List<Connection> connectionPool;
    private int maxConnections = 5;
    
    /**
     * Private constructor to prevent external instantiation.
     */
    private DatabaseManager() {
        this.connectionPool = new ArrayList<>();
    }
    
    /**
     * Gets the singleton instance of DatabaseManager.
     * Initializes database if not already done.
     * 
     * @return Singleton DatabaseManager instance
     */
    public static synchronized DatabaseManager getInstance(String dbPath) {
        if (instance == null) {
            instance = new DatabaseManager();
            
            // Initialize connection pool
            for (int i = 0; i < maxConnections; i++) {
                try {
                    String url = "jdbc:sqlite:" + dbPath;
                    Connection conn = DriverManager.getConnection(url);
                    instance.connectionPool.add(conn);
                    
                    // Create tables on first initialization
                    if (!instance.initialized) {
                        instance.createTables();
                        instance.initialized = true;
                    }
                } catch (SQLException e) {
                    System.err.println("Error creating database connection: " + e.getMessage());
                }
            }
        }
        return instance;
    }
    
    /**
     * Creates necessary tables for log storage.
     */
    private void createTables() throws SQLException {
        String createLogsTable = 
            "CREATE TABLE IF NOT EXISTS logs (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "timestamp TEXT NOT NULL, " +
            "level TEXT NOT NULL, " +
            "source TEXT, " +
            "message TEXT NOT NULL, " +
            "raw_data TEXT" +
            ")";
        
        String createIndex = 
            "CREATE INDEX IF NOT EXISTS idx_logs_timestamp ON logs(timestamp)";
        
        try (Connection conn = getConnection(); 
             PreparedStatement stmt1 = conn.prepareStatement(createLogsTable);
             PreparedStatement stmt2 = conn.prepareStatement(createIndex)) {
            
            stmt1.executeUpdate();
            stmt2.executeUpdate();
            System.out.println("Database tables created successfully.");
        }
    }
    
    /**
     * Gets a connection from the pool.
     */
    private Connection getConnection() throws SQLException {
        if (connectionPool.isEmpty()) {
            // Create new connection if none available
            String url = "jdbc:sqlite:" + DEFAULT_DB_PATH;
            return DriverManager.getConnection(url);
        } else {
            // Return first available connection
            return connectionPool.get(0);
        }
    }
    
    /**
     * Inserts a single log entry into the database.
     */
    public void insertLog(String timestamp, String level, 
                         String source, String message, String rawData) {
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                 "INSERT INTO logs (timestamp, level, source, message, raw_data)" +
                 " VALUES (?, ?, ?, ?, ?)") {
            
            stmt.setString(1, timestamp);
            stmt.setString(2, level);
            stmt.setString(3, source);
            stmt.setString(4, message);
            stmt.setString(5, rawData);
            
            int rowsAffected = stmt.executeUpdate();
            if (rowsAffected > 0) {
                System.out.println("Inserted log entry: " + timestamp);
            } else {
                System.err.println("Failed to insert log entry.");
            }
        } catch (SQLException e) {
            System.err.println("Error inserting log: " + e.getMessage());
            throw new RuntimeException(e);
        }
    }
    
    /**
     * Inserts multiple log entries efficiently.
     */
    public void batchInsertLogs(List<LogEntry> logs, int batchSize) throws SQLException {
        if (logs.isEmpty()) return;
        
        String insertSql = "INSERT INTO logs (timestamp, level, source, message, raw_data)" +
                          " VALUES (?, ?, ?, ?, ?)";
        
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(insertSql)) {
            
            for (int i = 0; i < logs.size(); i++) {
                LogEntry entry = logs.get(i);
                
                if (i % batchSize == 0 && !conn.isClosed()) {
                    // Commit every batch
                    conn.commit();
                    
                    // Reset statement to reuse it
                    stmt.clearParameters();
                }
                
                stmt.setString(1, entry.timestamp);
                stmt.setString(2, entry.level);
                stmt.setString(3, entry.source);
                stmt.setString(4, entry.message);
                stmt.setString(5, entry.rawData);
                stmt.addBatch();
            }
            
            // Execute remaining batch and commit all
            if (!conn.isClosed()) {
                conn.commit();
            }
        } catch (SQLException e) {
            System.err.println("Error in batch insert: " + e.getMessage());
            throw new RuntimeException(e);
        }
    }
    
    /**
     * Retrieves log count for a specific date range.
     */
    public long getLogCount(String startDate, String endDate) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                 "SELECT COUNT(*) FROM logs WHERE timestamp BETWEEN ? AND ?") {
            
            stmt.setString(1, startDate);
            stmt.setString(2, endDate);
            
            ResultSet rs = stmt.executeQuery();
            return rs.next() ? rs.getLong(1) : 0;
        } catch (SQLException e) {
            System.err.println("Error getting log count: " + e.getMessage());
            throw new RuntimeException(e);
        }
    }
    
    /**
     * Gets error logs within a time range.
     */
    public List<LogEntry> getErrorLogs(String startDate, String endDate) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                 "SELECT id, timestamp, level, source, message, raw_data FROM logs" +
                 " WHERE timestamp BETWEEN ? AND ? AND level IN ('ERROR', 'FATAL')") {
            
            stmt.setString(1, startDate);
            stmt.setString(2, endDate);
            
            List<LogEntry> errorLogs = new ArrayList<>();
            ResultSet rs = stmt.executeQuery();
            
            while (rs.next()) {
                LogEntry entry = new LogEntry();
                entry.id = rs.getInt("id");
                entry.timestamp = rs.getString("timestamp");
                entry.level = rs.getString("level");
                entry.source = rs.getString("source");
                entry.message = rs.getString("message");
                entry.rawData = rs.getString("raw_data");
                
                errorLogs.add(entry);
            }
            
            return errorLogs;
        } catch (SQLException e) {
            System.err.println("Error retrieving error logs: " + e.getMessage());
            throw new RuntimeException(e);
        }
    }
    
    /**
     * Gets log statistics for a specific date.
     */
    public LogStatistics getDailyStats(String dateStr) throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                 "SELECT level, COUNT(*) as count FROM logs" +
                 " WHERE DATE(timestamp) = ? GROUP BY level") {
            
            stmt.setString(1, dateStr);
            
            LogStatistics stats = new LogStatistics(dateStr);
            ResultSet rs = stmt.executeQuery();
            
            while (rs.next()) {
                String level = rs.getString("level");
                long count = rs.getLong("count");
                
                switch (level) {
                    case "INFO":
                        stats.infoCount = count;
                        break;
                    case "DEBUG":
                        stats.debugCount = count;
                        break;
                    case "WARN":
                        stats.warnCount = count;
                        break;
                    case "ERROR":
                        stats.errorCount = count;
                        break;
                    default:
                        stats.otherCount += count;
                }
            }
            
            return stats;
        } catch (SQLException e) {
            System.err.println("Error getting daily statistics: " + e.getMessage());
            throw new RuntimeException(e);
        }
    }
    
    /**
     * Clears all logs from the database.
     */
    public void clearAllLogs() throws SQLException {
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement("DELETE FROM logs")) {
            
            int deleted = stmt.executeUpdate();
            System.out.println("Cleared " + deleted + " log entries.");
        } catch (SQLException e) {
            System.err.println("Error clearing logs: " + e.getMessage());
            throw new RuntimeException(e);
        }
    }
    
    /**
     * Closes all connections in the pool.
     */
    public void close() throws SQLException {
        for (Connection conn : connectionPool) {
            if (!conn.isClosed()) {
                try {
                    conn.close();
                } catch (SQLException e) {
                    System.err.println("Error closing connection: " + e.getMessage());
                }
            }
        }
        
        // Clear the pool after closing all connections
        this.connectionPool.clear();
    }
    
    /**
     * Inner class to represent a log entry.
     */
    public static class LogEntry {
        private int id;
        private String timestamp;
        private String level;
        private String source;
        private String message;
        private String rawData;
        
        // Getters and setters
        public int getId() { return id; }
        public void setId(int id) { this.id = id; }
        
        public String getTimestamp() { return timestamp; }
        public void setTimestamp(String timestamp) { this.timestamp = timestamp; }
        
        public String getLevel() { return level; }
        public void setLevel(String level) { this.level = level; }
        
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
        
        public String getRawData() { return rawData; }
        public void setRawData(String rawData) { this.rawData = rawData; }
    }
    
    /**
     * Inner class to hold daily log statistics.
     */
    public static class LogStatistics {
        private String dateStr;
        private long infoCount = 0;
        private long debugCount = 0;
        private long warnCount = 0;
        private long errorCount = 0;
        private long otherCount = 0;
        
        public LogStatistics(String date) {
            this.dateStr = date;
        }
        
        // Getters and setters for all fields
        public String getDate() { return dateStr; }
        public void setDate(String date) { this.dateStr = date; }
        
        public long getInfoCount() { return infoCount; }
        public void setInfoCount(long count) { this.infoCount = count; }
        
        public long getDebugCount() { return debugCount; }
        public void setDebugCount(long count) { this.debugCount = count; }
        
        public long getWarnCount() { return warnCount; }
        public void setWarnCount(long count) { this.warnCount = count; }
        
        public long getErrorCount() { return errorCount; }
        public void setErrorCount(long count) { this.errorCount = count; }
        
        public long getOtherCount() { return otherCount; }
        public void setOtherCount(long count) { this.otherCount = count; }
    }
}