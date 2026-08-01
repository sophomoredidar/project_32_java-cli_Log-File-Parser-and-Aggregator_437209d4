package com.logparser.aggregator;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Core service for collecting and aggregating parsed log data from multiple sources.
 */
public class AggregatorService {
    
    private final List<LogEntry> collectedEntries = new ArrayList<>();
    private final Map<String, Set<Long>> sourceTimestamps = new HashMap<>();
    private final int maxRetentionSize;
    private boolean isRunning = true;
    
    public AggregatorService(int maxRetentionSize) {
        this.maxRetentionSize = maxRetentionSize;
    }
    
    /**
     * Adds a log entry to the aggregator.
     */
    public void addEntry(LogEntry entry) {
        synchronized (this) {
            if (!isRunning) return;
            
            collectedEntries.add(entry);
            
            // Maintain size limit by removing oldest entries
            while (collectedEntries.size() > maxRetentionSize) {
                LogEntry removed = collectedEntries.remove(0);
                sourceTimestamps.entrySet().removeIf(e -> 
                    e.getValue().containsLong(removed.getTimestamp()) ||
                    !e.getKey().equals(entry.getSourceId()));
            }
        }
    }
    
    /**
     * Retrieves all entries within a time range.
     */
    public List<LogEntry> getEntriesInRange(LocalDateTime start, LocalDateTime end) {
        synchronized (this) {
            return collectedEntries.stream()
                .filter(e -> e.getTimestamp().isAfter(start.atZone(java.time.ZoneId.systemDefault()).toInstant()) && 
                           e.getTimestamp().isBefore(end.atZone(java.time.ZoneId.systemDefault()).toInstant()))
                .collect(Collectors.toList());
        }
    }
    
    /**
     * Retrieves entries filtered by severity level.
     */
    public List<LogEntry> getEntriesByLevel(String level) {
        synchronized (this) {
            return collectedEntries.stream()
                .filter(e -> e.getSeverity().equalsIgnoreCase(level))
                .collect(Collectors.toList());
        }
    }
    
    /**
     * Retrieves entries from a specific source.
     */
    public List<LogEntry> getEntriesBySource(String sourceId) {
        synchronized (this) {
            return collectedEntries.stream()
                .filter(e -> e.getSourceId().equals(sourceId))
                .collect(Collectors.toList());
        }
    }
    
    /**
     * Retrieves entries matching a keyword pattern.
     */
    public List<LogEntry> getEntriesByKeyword(String keyword) {
        synchronized (this) {
            return collectedEntries.stream()
                .filter(e -> e.getMessage().contains(keyword))
                .collect(Collectors.toList());
        }
    }
    
    /**
     * Retrieves aggregated statistics from the aggregator.
     */
    public AggregationStats getAggregatedStats() {
        synchronized (this) {
            int totalEntries = collectedEntries.size();
            
            Set<String> uniqueSources = new HashSet<>();
            Set<Integer> errorLevels = new HashSet<>();
            
            for (LogEntry entry : collectedEntries) {
                uniqueSources.add(entry.getSourceId());
                if ("ERROR".equalsIgnoreCase(entry.getSeverity())) {
                    errorLevels.add(entry.getErrorLevel());
                }
            }
            
            LocalDateTime minTime = null;
            LocalDateTime maxTime = null;
            for (LogEntry entry : collectedEntries) {
                if (minTime == null || entry.getTimestamp().isBefore(minTime)) {
                    minTime = entry.getTimestamp();
                }
                if (maxTime == null || entry.getTimestamp().isAfter(maxTime)) {
                    maxTime = entry.getTimestamp();
                }
            }
            
            Map<Integer, Long> errorsByLevel = new HashMap<>();
            for (LogEntry entry : collectedEntries) {
                if ("ERROR".equalsIgnoreCase(entry.getSeverity())) {
                    errorsByLevel.merge(entry.getErrorLevel(), 1L, Long::sum);
                }
            }
            
            return new AggregationStats(totalEntries, uniqueSources.size(), errorLevels.size(), 
                                       minTime, maxTime, errorsByLevel);
        }
    }
    
    /**
     * Retrieves entries grouped by severity level.
     */
    public Map<String, List<LogEntry>> getEntriesGroupedBySeverity() {
        synchronized (this) {
            return collectedEntries.stream()
                .collect(Collectors.groupingBy(LogEntry::getSeverity));
        }
    }
    
    /**
     * Retrieves entries grouped by source.
     */
    public Map<String, List<LogEntry>> getEntriesGroupedBySource() {
        synchronized (this) {
            return collectedEntries.stream()
                .collect(Collectors.groupingBy(LogEntry::getSourceId));
        }
    }
    
    /**
     * Retrieves entries grouped by timestamp hour.
     */
    public Map<String, List<LogEntry>> getEntriesGroupedByHour() {
        synchronized (this) {
            return collectedEntries.stream()
                .collect(Collectors.groupingBy(e -> 
                    e.getTimestamp().getHour() + ":" + e.getTimestamp().getMinute());
                );
        }
    }
    
    /**
     * Clears all collected entries.
     */
    public void clearAll() {
        synchronized (this) {
            collectedEntries.clear();
            sourceTimestamps.clear();
        }
    }
    
    /**
     * Stops the aggregator service, preventing new entries from being added.
     */
    public void stop() {
        isRunning = false;
    }
    
    /**
     * Returns whether the aggregator is currently accepting entries.
     */
    public boolean isRunning() {
        return isRunning;
    }
    
    /**
     * Gets a snapshot of all collected entries (for external processing).
     */
    public List<LogEntry> getSnapshot() {
        synchronized (this) {
            return new ArrayList<>(collectedEntries);
        }
    }
}