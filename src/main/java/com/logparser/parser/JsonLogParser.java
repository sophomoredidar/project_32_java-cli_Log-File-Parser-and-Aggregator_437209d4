package com.logparser.parser;

import org.json.JSONObject;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Specialized parser for JSON-formatted log files.
 * Each line in the input file is expected to be a valid JSON object representing a single log entry.
 */
public class JsonLogParser implements LogParserInterface {

    private static final String DEFAULT_DATE_FORMAT = "yyyy-MM-dd HH:mm:ss.SSS";
    
    /**
     * Represents a parsed log entry extracted from JSON data.
     */
    public static class LogEntry {
        private LocalDateTime timestamp;
        private String level;
        private String message;
        private String source;
        private Map<String, Object> metadata = new HashMap<>();

        // Constructors and getters/setters would be here in full implementation
        public LogEntry() {}

        public LocalDateTime getTimestamp() { return timestamp; }
        public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }

        public String getLevel() { return level; }
        public void setLevel(String level) { this.level = level; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }

        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }

        public Map<String, Object> getMetadata() { return metadata; }
    }

    private DateTimeFormatter dateParser;
    
    /**
     * Default constructor using standard ISO format.
     */
    public JsonLogParser() {
        this.dateParser = DateTimeFormatter.ofPattern(DEFAULT_DATE_FORMAT);
    }

    /**
     * Constructor with custom date format pattern.
     */
    @SuppressWarnings("unchecked")
    public JsonLogParser(String dateFormat) throws ParseException {
        try {
            this.dateParser = DateTimeFormatter.ofPattern(dateFormat);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid date format: " + dateFormat, e);
        }
    }

    /**
     * Parses a JSON log file and returns a list of LogEntry objects.
     */
    @Override
    public List<LogEntry> parseFile(String filePath) throws IOException {
        if (filePath == null || filePath.trim().isEmpty()) {
            return new ArrayList<>();
        }

        File file = new File(filePath);
        
        // Handle non-existent files gracefully
        if (!file.exists() && !Paths.get(filePath).toAbsolutePath().normalize().startsWith(System.getProperty("user.dir"))) {
            throw new FileNotFoundException("Log file not found: " + filePath);
        }

        List<LogEntry> entries = new ArrayList<>();
        
        try (BufferedReader reader = Files.newBufferedReader(Paths.get(filePath))) {
            String line;
            int lineNumber = 0;
            
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                
                // Skip empty lines and comments
                if (line.trim().isEmpty() || line.startsWith("#")) {
                    continue;
                }

                try {
                    JSONObject jsonEntry = new JSONObject(line);
                    
                    LogEntry entry = parseJsonLine(jsonEntry, lineNumber);
                    entries.add(entry);
                    
                } catch (JSONException e) {
                    // Log warning for malformed JSON lines but continue parsing
                    System.err.println("Warning: Failed to parse line " + lineNumber + ": " + 
                                   e.getMessage() + ". Skipping.");
                }
            }
        }

        return entries;
    }

    /**
     * Parses a single JSON object representing one log entry.
     */
    private LogEntry parseJsonLine(JSONObject json, int lineNum) {
        LogEntry entry = new LogEntry();
        
        // Extract timestamp if present
        String timestampStr = getString(json, "timestamp", "time", "ts");
        if (timestampStr != null && !timestampStr.isEmpty()) {
            try {
                LocalDateTime parsedTime;
                
                // Try ISO format first (most common for JSON logs)
                try {
                    entry.setTimestamp(LocalDateTime.parse(timestampStr));
                } catch (Exception e) {
                    // Fall back to pattern-based parsing
                    try {
                        entry.setTimestamp(dateParser.parse(timestampStr, LocalDateTime::from));
                    } catch (ParseException pe) {
                        System.err.println("Warning: Could not parse timestamp at line " + 
                                       lineNum + ": " + timestampStr);
                    }
                }
            } catch (Exception e) {
                System.err.println("Warning: Timestamp parsing failed at line " + lineNum);
            }
        }

        // Extract log level
        String level = getString(json, "level", "severity");
        if (level != null && !level.isEmpty()) {
            entry.setLevel(level.toUpperCase());
        } else if (json.has("log_level")) {
            entry.setLevel(getString(json, "log_level"));
        }

        // Extract message/content
        String message = getString(json, "message", "msg", "text");
        if (message != null && !message.isEmpty()) {
            entry.setMessage(message);
        } else if (json.has("content")) {
            entry.setMessage(getString(json, "content"));
        }

        // Extract source/component name
        String source = getString(json, "source", "component", "logger");
        if (source != null && !source.isEmpty()) {
            entry.setSource(source);
        } else if (json.has("file")) {
            entry.setSource(getString(json, "file"));
        }

        // Extract additional metadata fields
        extractMetadata(json, entry);

        return entry;
    }

    /**
     * Safely extracts a string value from JSON using multiple possible field names.
     */
    private String getString(JSONObject json, String... fieldNames) {
        for (String fieldName : fieldNames) {
            if (json.has(fieldName)) {
                Object obj = json.get(fieldName);
                return obj instanceof String ? ((String) obj).trim() : null;
            }
        }
        return null;
    }

    /**
     * Extracts additional metadata fields from the JSON object.
     */
    private void extractMetadata(JSONObject json, LogEntry entry) {
        // Common metadata fields to extract
        String[] metaFields = {"user_id", "session_id", "request_id", 
                              "trace_id", "span_id", "correlation_id"};

        for (String field : metaFields) {
            if (json.has(field)) {
                Object value = json.get(field);
                
                // Store as string representation to preserve types
                entry.getMetadata().put(field, 
                    value instanceof String ? ((String) value).trim() : 
                    value.toString());
            }
        }

        // Extract any additional custom fields not in predefined list
        for (String key : json.keySet()) {
            if (!json.has("timestamp") && !json.has("level") && 
                !json.has("message") && !json.has("source")) {
                
                Object value = json.get(key);
                entry.getMetadata().put(key, 
                    value instanceof String ? ((String) value).trim() : 
                    value.toString());
            }
        }
    }

    /**
     * Parses a string from input stream (for streaming scenarios).
     */
    @Override
    public List<LogEntry> parseStream(InputStream inputStream, int bufferSize) throws IOException {
        if (inputStream == null || !isReadable(inputStream)) {
            return new ArrayList<>();
        }

        // Wrap in buffered reader for efficient line-by-line reading
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                inputStream), Math.max(bufferSize, 8192))) {
            return parseFileFromReader(reader);
        }
    }

    /**
     * Parses a string from input stream with default buffer size.
     */
    @Override
    public List<LogEntry> parseStream(InputStream inputStream) throws IOException {
        return parseStream(inputStream, 8192);
    }

    private boolean isReadable(InputStream stream) {
        try (InputStream test = new ByteArrayInputStream(new byte[0])) {
            // Simple check - in real implementation would verify actual readability
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Parses log entries from a BufferedReader.
     */
    private List<LogEntry> parseFileFromReader(BufferedReader reader) throws IOException {
        List<LogEntry> entries = new ArrayList<>();
        
        String line;
        int lineNumber = 0;
        
        while ((line = reader.readLine()) != null) {
            lineNumber++;
            
            // Skip empty lines and comments
            if (line.trim().isEmpty() || line.startsWith("#")) {
                continue;
            }

            try {
                JSONObject jsonEntry = new JSONObject(line);
                
                LogEntry entry = parseJsonLine(jsonEntry, lineNumber);
                entries.add(entry);
                
            } catch (JSONException e) {
                System.err.println("Warning: Failed to parse line " + 
                               lineNumber + ": " + e.getMessage() + ". Skipping.");
            }
        }

        return entries;
    }

    /**
     * Parses a single JSON string directly.
     */
    @Override
    public List<LogEntry> parseJsonString(String jsonContent) {
        if (jsonContent == null || jsonContent.trim().isEmpty()) {
            return new ArrayList<>();
        }

        // Handle both single object and array of objects
        try {
            JSONObject root = new JSONObject(jsonContent);
            
            List<LogEntry> entries;
            
            if (root.isArray() && root.length() > 0) {
                // Array of log entries
                entries = new ArrayList<>();
                for (int i = 0; i < root.length(); i++) {
                    JSONObject entryJson = root.getJSONObject(i);
                    LogEntry entry = parseJsonLine(entryJson, i + 1);
                    entries.add(entry);
                }
            } else if (root.has("entries") && root.getJSONArray("entries").length() > 0) {
                // Nested array structure
                JSONObject entriesArray = root.getJSONObject("entries");
                entries = new ArrayList<>();
                for (int i = 0; i < entriesArray.length(); i++) {
                    JSONObject entryJson = entriesArray.getJSONObject(i);
                    LogEntry entry = parseJsonLine(entryJson, i + 1);
                    entries.add(entry);
                }
            } else if (!root.has("entries")) {
                // Single log object - wrap it in a list
                List<LogEntry> singleEntry = new ArrayList<>();
                JSONObject entryJson = root;
                LogEntry entry = parseJsonLine(entryJson, 1);
                singleEntry.add(entry);
                return singleEntry;
            } else {
                // Other nested structure - try to find log entries recursively
                entries = extractFromNestedStructure(root);
            }

        } catch (JSONException e) {
            System.err.println("Error parsing JSON string: " + e.getMessage());
            return new ArrayList<>();
        }

        return entries;
    }

    /**
     * Recursively extracts log entries from nested JSON structures.
     */
    private List<LogEntry> extractFromNestedStructure(JSONObject root) {
        List<LogEntry> entries = new ArrayList<>();
        
        // Check for common nesting patterns
        String[] entryKeys = {"data", "records", "logs", "entries", "items"};
        
        for (String key : entryKeys) {
            if (root.has(key)) {
                Object value = root.get(key);
                
                if (value instanceof JSONArray && ((JSONArray) value).length() > 0) {
                    // Array of objects
                    for (int i = 0; i < ((JSONArray) value).length(); i++) {
                        JSONObject entryJson = ((JSONArray) value).getJSONObject(i);
                        LogEntry entry = parseJsonLine(entryJson, i + 1);
                        entries.add(entry);
                    }
                } else if (value instanceof JSONObject && !entryKeys.contains(key)) {
                    // Single object - treat as one log entry
                    JSONObject entryJson = ((JSONObject) value);
                    LogEntry entry = parseJsonLine(entryJson, 1);
                    entries.add(entry);
                }
            }
        }

        return entries;
    }

    /**
     * Sets the date format parser for custom timestamp formats.
     */
    public void setDateFormat(String pattern) {
        try {
            this.dateParser = DateTimeFormatter.ofPattern(pattern);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid date format: " + pattern, e);
        }
    }

    /**
     * Gets the current date format parser.
     */
    public String getDateFormat() {
        return DEFAULT_DATE_FORMAT;
    }

    /**
     * Parses a single JSON string and returns its LogEntry (convenience method).
     */
    @Override
    public List<LogEntry> parseJson(String json) throws ParseException, IOException {
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<>();
        }

        try {
            JSONObject root = new JSONObject(json);
            
            // Handle array of entries
            if (root.isArray() && root.length() > 0) {
                List<LogEntry> entries = new ArrayList<>();
                for (int i = 0; i < root.length(); i++) {
                    JSONObject entryJson = root.getJSONObject(i);
                    LogEntry entry = parseJsonLine(entryJson, i + 1);
                    entries.add(entry);
                }
                return entries;
            }

            // Handle single object or nested structure
            List<LogEntry> result = new ArrayList<>();
            
            if (root.has("entries") && root.getJSONArray("entries").length() > 0) {
                JSONObject entriesArray = root.getJSONObject("entries");
                for (int i = 0; i < entriesArray.length(); i++) {
                    JSONObject entryJson = entriesArray.getJSONObject(i);
                    LogEntry entry = parseJsonLine(entryJson, i + 1);
                    result.add(entry);
                }
            } else if (!root.has("entries")) {
                // Single log object or nested structure
                List<LogEntry> singleOrNested = extractFromNestedStructure(root);
                return singleOrNested;
            }

        } catch (JSONException e) {
            throw new IOException("Invalid JSON format: " + json, e);
        }

        return new ArrayList<>();
    }

    /**
     * Validates if a string is valid JSON before parsing.
     */
    public boolean isValidJson(String jsonString) {
        try {
            JSONObject root = new JSONObject(jsonString);
            // If we get here without exception, it's valid JSON
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    /**
     * Returns a summary statistics of parsed log entries.
     */
    public LogSummary getStatistics(List<LogEntry> entries) {
        if (entries == null ||