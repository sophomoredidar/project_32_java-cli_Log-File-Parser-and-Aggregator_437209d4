package com.logparser.output;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;

/**
 * OutputFormatter - Formats aggregated log data for console display.
 * 
 * This class provides various formatting options including:
 * - Timestamp formatting with customizable patterns
 * - Log level colorization (optional)
 * - Message truncation and wrapping
 * - Different output styles (compact, detailed, tabular)
 */
public class OutputFormatter {

    // Default configuration constants
    private static final int DEFAULT_MAX_LINE_LENGTH = 80;
    private static final String DATE_FORMAT_PATTERN = "yyyy-MM-dd HH:mm:ss";
    
    // Format options stored in a map for flexibility
    private Map<String, Object> formatOptions;
    
    public OutputFormatter() {
        this.formatOptions = new HashMap<>();
        initializeDefaultOptions();
    }

    /** Initialize default formatting options */
    private void initializeDefaultOptions() {
        // Default configuration - can be overridden via set methods
    }

    /** Set maximum line length for wrapping */
    public OutputFormatter withMaxLineLength(int maxLength) {
        this.formatOptions.put("maxLineLength", Integer.valueOf(maxLength));
        return this;
    }

    /** Set date/time format pattern */
    public OutputFormatter withDateFormat(String pattern) {
        this.formatOptions.put("dateFormat", pattern);
        return this;
    }

    /** Enable or disable ANSI color codes for log levels */
    public OutputFormatter withColor(boolean enabled) {
        this.formatOptions.put("colorEnabled", Boolean.valueOf(enabled));
        return this;
    }

    /** Set output style: COMPACT, DETAILED, TABULAR */
    public OutputFormatter withStyle(String style) {
        this.formatOptions.put("outputStyle", style);
        return this;
    }

    /** Format a single log entry for console display */
    public String formatLogEntry(Map<String, Object> entry) {
        if (entry == null || entry.isEmpty()) {
            return "[No data]";
        }

        // Get configuration values with defaults
        int maxLineLength = getMaxLineLength();
        DateTimeFormatter dateFormatter = getDateTimeFormatter();
        boolean colorEnabled = isColorEnabled();
        String outputStyle = getOutputStyle();

        StringBuilder formattedEntry = new StringBuilder();

        if ("COMPACT".equals(outputStyle)) {
            // Compact format: timestamp | level | message (truncated)
            return compactFormat(entry, dateFormatter);
        } else if ("DETAILED".equals(outputStyle)) {
            // Detailed format with all fields and metadata
            return detailedFormat(entry, dateFormatter);
        } else if ("TABULAR".equals(outputStyle)) {
            // Tabular format for multiple entries comparison
            return tabularFormat(entry, dateFormatter);
        }

        // Default to compact style
        return compactFormat(entry, dateFormatter);
    }

    /** Format a list of log entries */
    public String formatLogEntries(List<Map<String, Object>> entries) {
        if (entries == null || entries.isEmpty()) {
            return "No log entries to display.";
        }

        StringBuilder output = new StringBuilder();
        
        // Add header separator for tabular mode
        boolean isTabular = getOutputStyle().equals("TABULAR");
        if (isTabular) {
            output.append("+").repeat(80).append("\n");
            output.append("|  Timestamp    | Level   | Message Preview\n");
            output.append("+".repeat(80).append("\n"));
        }

        for (Map<String, Object> entry : entries) {
            String formatted = formatLogEntry(entry);
            
            if (!isTabular && isColorEnabled()) {
                // Apply ANSI color codes based on log level
                formatted = applyLogLevelColors(formatted);
            }
            
            output.append(formatted).append("\n");

            // Truncate long entries in compact mode
            int maxLen = getMaxLineLength();
            if (output.length() > maxLen && isTabular) {
                break;
            }
        }

        return output.toString();
    }

    /** Compact format: timestamp | level | message */
    private String compactFormat(Map<String, Object> entry, DateTimeFormatter dateFormatter) {
        StringBuilder sb = new StringBuilder();
        
        // Format and append timestamp
        if (entry.containsKey("timestamp")) {
            Object tsObj = entry.get("timestamp");
            if (tsObj instanceof java.time.LocalDateTime || 
                tsObj instanceof java.util.Date) {
                String formattedTs;
                if (tsObj instanceof java.time.LocalDateTime) {
                    formattedTs = ((java.time.LocalDateTime) tsObj).format(dateFormatter);
                } else {
                    formattedTs = new java.text.SimpleDateFormat(dateFormatter.toString())
                        .format(new java.util.Date());
                }
                sb.append(formattedTs).append(" | ");
            }
        }

        // Format and append log level with color if enabled
        String level = "INFO";
        Object levelObj = entry.getOrDefault("level", "INFO");
        
        if (isColorEnabled()) {
            switch ((String) levelObj) {
                case "ERROR":
                    sb.append("\u001B[31m").append(level).append("\u001B[0m | "); // Red
                    break;
                case "WARN":
                    sb.append("\u001B[33m").append(level).append("\u001B[0m | "); // Yellow
                    break;
                case "DEBUG":
                    sb.append("\u001B[36m").append(level).append("\u001B[0m |