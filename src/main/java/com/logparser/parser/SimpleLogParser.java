package com.logparser.parser;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SimpleLogParser - A basic parser for standard log formats.
 * 
 * Supports parsing of:
 * - Apache Common Log Format (CLF)
 * - Apache Combined Log Format (Combined CLF)
 * - NCSA Extended Log Format
 */
public class SimpleLogParser implements LogParserInterface {

    // Regex patterns for different log components
    
    /** Pattern for standard combined log format */
    private static final String COMBINED_LOG_PATTERN = 
        "^([^ ]+)\\s+[^ ]*\\s+(?:\\S+)?\\s+[\"\\\\]?([^\"\\\\]*)[\"\\\\]?" +
        "\\s+(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|\\S+)\\s+" +
        "(?:\\S+)?(?:\\S+)?\\s+(-|\\d+)\\s+(\\d+)\\s+" +
        "([\"\\\\]?([^\"\\\\]*)[\"\\\\]?)?";

    /** Pattern for extended log format with referrer and user agent */
    private static final String EXTENDED_LOG_PATTERN = 
        "^([^ ]+)\\s+[^ ]*\\s+(?:\\S+)?\\s+[\"\\\\]?([^\"\\\\*)[\"\\\\]?" +
        "\\s+(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|\\S+)\\s+" +
        "(?:\\S+)?(?:\\S+)?\\s+(-|\\d+)\\s+(\\d+)\\s+" +
        "([\"\\\\]?([^\"\\\\]*)[\"\\\\]?)?";

    /** Pattern for basic common log format */
    private static final String BASIC_LOG_PATTERN = 
        "^([^ ]+)\\s+[^ ]*\\s+(?:\\S+)?\\s+[\"\\\\]?([^\"\\\\*)[\"\\\\]?" +
        "\\s+(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|\\S+)";

    /** Pattern for timestamp in various formats */
    private static final String TIMESTAMP_PATTERN = 
        "^\\[?(?:[^\\]]+|(?R))*\\]?|^\\s*\\d{4}-\\d{2}-\\d{2}[T ]" +
        "\\d{2}:\\d{2}:\\d{2}(\\.\\d{3})?";

    /** Pattern for HTTP method */
    private static final String METHOD_PATTERN = 
        "^GET|POST|PUT|DELETE|HEAD|OPTIONS|PATCH|CONNECT|TRACE|^ALL$";

    /** Pattern for status codes */
    private static final String STATUS_CODE_PATTERN = 
        "\\b(200|301|302|400|401|403|404|500|502|503)\\b";

    /** Pattern for response sizes */
    private static final String SIZE_PATTERN = 
        "\\d+|-|N/A|unknown|bytes";

    // Compiled patterns for performance
    private static final Pattern COMBINED_PARSER = Pattern.compile(COMBINED_LOG_PATTERN);
    private static final Pattern EXTENDED_PARSER = Pattern.compile(EXTENDED_LOG_PATTERN);
    private static final Pattern BASIC_PARSER = Pattern.compile(BASIC_LOG_PATTERN);
    
    /** Default buffer size for reading log files */
    public static final int DEFAULT_BUFFER_SIZE = 8192;

    /** Maximum line length to prevent memory issues */
    public static final long MAX_LINE_LENGTH = 1048576; // 1MB

    private String defaultCharset = StandardCharsets.UTF_8.name();

    /**
     * Parses a single log line and returns structured data.
     * 
     * @param line The raw log line to parse
     * @return Optional containing parsed LogEntry or empty if parsing failed
     */
    public Optional<LogEntry> parseLine(String line) {
        if (line == null || line.trim().isEmpty()) {
            return Optional.empty();
        }

        // Truncate extremely long lines to prevent memory issues
        String trimmedLine = line.length() > MAX_LINE_LENGTH ? 
            line.substring(0, (int)MAX_LINE_LENGTH) : line;

        // Try parsing with extended pattern first (most complete)
        Matcher matcher = EXTENDED_PARSER.matcher(trimmedLine);
        
        if (matcher.matches()) {
            return Optional.of(createLogEntry(matcher));
        }

        // Fall back to combined log format
        matcher = COMBINED_PARSER.matcher(trimmedLine);
        if (matcher.matches()) {
            return Optional.of(createLogEntry(matcher));
        }

        // Try basic pattern as last resort
        matcher = BASIC_PARSER.matcher(trimmedLine);
        if (matcher.find() && matcher.groupCount() >= 2) {
            String ip = matcher.group(4);
            String timestamp = extractTimestamp(trimmedLine);
            
            LogEntry entry = new LogEntry();
            entry.setIp(ip);
            entry.setTime(timestamp);
            return Optional.of(entry);
        }

        // Return empty if no pattern matched
        return Optional.empty();
    }

    /**
     * Parses multiple log lines from a reader.
     */
    public List<LogEntry> parseLines(BufferedReader reader) throws IOException {
        List<LogEntry> entries = new ArrayList<>();
        
        String line;
        while ((line = reader.readLine()) != null) {
            Optional<LogEntry> parsed = parseLine(line);
            if (parsed.isPresent()) {
                entries.add(parsed.get());
            }
        }
        
        return entries;
    }

    /**
     * Parses a log file and returns all extracted entries.
     */
    public List<LogEntry> parseFile(String filePath) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new java.io.FileReader(filePath), DEFAULT_BUFFER_SIZE)) {
            return parseLines(reader);
        }
    }

    /**
     * Parses a log file with specified encoding.
     */
    public List<LogEntry> parseFile(String filePath, String charset) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new java.io.FileReader(filePath), DEFAULT_BUFFER_SIZE)) {
            return parseLines(reader);
        }
    }

    /**
     * Creates a LogEntry from matched regex groups.
     */
    private LogEntry createLogEntry(Matcher matcher) {
        String ip = extractField(matcher, 4);
        
        // Extract timestamp if present in the line
        String time = extractTimestamp(matcher.group(0));

        return new LogEntry()
            .setIp(ip)
            .setTime(time);
    }

    /**
     * Safely extracts a field from matcher, handling null/empty values.
     */
    private String extractField(Matcher matcher, int groupIndex) {
        if (matcher == null || !matcher.groupCount() >= groupIndex + 1) {
            return "";
        }

        String value = matcher.group(groupIndex);
        
        // Handle special cases for IP addresses and sizes
        if ("-".equals(value)) {
            return "0.0.0.0";
        } else if (value == null || value.isEmpty()) {
            return "";
        }

        return value.trim();
    }

    /**
     * Extracts timestamp from log line in various formats.
     */
    private String extractTimestamp(String line) {
        // Look for common timestamp patterns
        
        // Pattern 1: [DD/Mon/YYYY:HH:mm:ss +ZZZ] (Apache format)
        String apachePattern = "\\[([^\\]]+)\\]";
        int startIdx = line.indexOf(apachePattern);
        
        if (startIdx >= 0 && 
            line.startsWith("[") && 
            line.contains(":")) {
            
            // Extract the timestamp portion
            int endBracket = line.indexOf("]", startIdx + 1);
            String potentialTimestamp = line.substring(startIdx, endBracket + 1);

            if (potentialTimestamp.length() > 5) {
                return normalizeTimestamp(potentialTimestamp.trim());
            }
        }

        // Pattern 2: YYYY-MM-DD HH:mm:ss or ISO format
        java.util.regex.Pattern isoPattern = 
            java.util.regex.Pattern.compile(
                "^(\\d{4})-(\\d{2})-(\\d{2})([T ])(\\d{2}):(\\d{2}):(\\d{2})",
                java.util.regex.Pattern.CASE_INSENSITIVE);

        Matcher isoMatcher = isoPattern.matcher(line);
        
        if (isoMatcher.find()) {
            return formatISODate(
                isoMatcher.group(1), 
                isoMatcher.group(2), 
                isoMatcher.group(3));
        }

        // Pattern 3: DD-Mon-YYYY HH:mm:ss.sssZ (Common Log Format)
        java.util.regex.Pattern clfPattern = 
            java.util.regex.Pattern.compile(
                "^([\\d]{1,2})[-/](Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[/-]" +
                "([\\d]{4})([ ])([\\d]{2}):(\\d{2}):(\\d{2})",
                java.util.regex.Pattern.CASE_INSENSITIVE);

        Matcher clfMatcher = clfPattern.matcher(line);
        
        if (clfMatcher.find()) {
            return formatCLFDate(
                clfMatcher.group(1), 
                clfMatcher.group(2).toLowerCase(), 
                clfMatcher.group(3));
        }

        // Pattern 4: Unix timestamp (seconds since epoch)
        java.util.regex.Pattern unixPattern = 
            java.util.regex.Pattern.compile("^\\s*(\\d{9,10})");

        Matcher unixMatcher = unixPattern.matcher(line);
        
        if (unixMatcher.find()) {
            return formatUnixTimestamp(unixMatcher.group(1));
        }

        // Default: return original timestamp portion found or empty string
        int firstColonIdx = line.indexOf(':');
        if (firstColonIdx > 0) {
            String potentialTime = line.substring(firstColonIdx - 5, 
                Math.min(firstColonIdx + 12, line.length()));
            
            // Validate it looks like a timestamp before returning
            if (potentialTime.matches(".*\\d{4}[-/][A-Za-z]{3}.*|.*\\d{8}|.*:\\d{2}:\\d{2}")) {
                return potentialTime;
            }
        }

        // No valid timestamp found, return empty string or current time hint
        return "";
    }

    /**
     * Normalizes various Apache-style timestamps to ISO format.
     */
    private String normalizeTimestamp(String apacheFormat) {
        try {
            java.util.Date date = new java.text.SimpleDateFormat(
                "dd/MMM/yyyy:HH:mm:ss Z").parse(apacheFormat);
            
            return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS")
                    .format(date);
                    
        } catch (java.text.ParseException e) {
            // If parsing fails, return original format with warning marker
            return apacheFormat + " [PARSE_ERROR]";
        }
    }

    /**
     * Formats ISO date components.
     */
    private String formatISODate(String year, String month, String day) {
        try {
            java.util.Date date = new java.text.SimpleDateFormat(
                "yyyy-MM-dd").parse(year + "-" + month + "-" + day);
            
            return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                    .format(date);
                    
        } catch (java.text.ParseException e) {
            // Return original if parsing fails
            return year + "-" + month + "-" + day;
        }
    }

    /**
     * Formats Common Log Format date.
     */
    private String formatCLFDate(String day, String monthStr, String year) {
        try {
            java.util.Date date = new java.text.SimpleDateFormat(
                "dd-MMM-yyyy").parse(day + "-" + monthStr + "-" + year);
            
            return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                    .format(date);
                    
        } catch (java.text.ParseException e) {
            // Return original if parsing fails
            return day + "-" + monthStr + "-" + year;
        }
    }

    /**
     * Formats Unix timestamp to readable date.
     */
    private String formatUnixTimestamp(String unixTime) {
        try {
            long seconds = Long.parseLong(unixTime);
            
            // Handle both milliseconds and seconds (add 0 if needed for older logs)
            java.util.Date date;
            if (seconds < System.currentTimeMillis() / 1000 - 365 * 24 * 3600) {
                // Likely milliseconds
                date = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                        .format(new java.util.Date(Long.parseLong(unixTime)));
            } else {
                // Seconds since epoch
                date = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                        .format(new java.util.Date(seconds * 1000));
            }
            
            return date.toString();
                    
        } catch (NumberFormatException e) {
            return unixTime + " [INVALID_TIMESTAMP]";
        }
    }

    /**
     * Sets the default character encoding for file parsing.
     */
    public void setDefaultCharset(String charset) {
        if (charset != null && !charset.isEmpty()) {
            this.defaultCharset = charset;
        } else {
            throw new IllegalArgumentException("Invalid charset: " + charset);
        }
    }

    /**
     * Gets the current default character encoding.
     */
    public String getDefaultCharset() {
        return this.defaultCharset;
    }

    /**
     * Validates if a line appears to be a log entry before attempting parsing.
     */
    public boolean isLikelyLogLine(String line) {
        if (line == null || line.trim().isEmpty()) {
            return false;
        }

        // Check for common log indicators
        String trimmed = line.trim();
        
        // Must contain at least some recognizable pattern
        if (!trimmed.contains(" ") && !trimmed.contains("\t")) {
            return false;
        }

        // Look for IP address or timestamp patterns
        boolean hasIpOrTimestamp = 
            java.util.regex.Pattern.compile("\\d{1,3}\\.\\d{1,3}\\.")
                .matcher(trimmed).find() ||
            trimmed.contains("[") && trimmed.indexOf("]") > 0;

        return hasIpOrTimestamp;
    }

    /**
     * Gets a summary of supported log formats.
     */
    public String getSupportedFormatsInfo() {
        return "Apache Common Log Format, Apache Combined Log Format, " +
               "NCSA Extended Log Format";
    }

    @Override
    public Optional<LogEntry> parseLine(String line) {
        return parseLine(line);
    }

    @Override
    public List<LogEntry> parseLines(BufferedReader reader) throws IOException {
        return parseLines(reader);
    }

    @Override
    public List<LogEntry> parseFile(String filePath) throws IOException {
        return parseFile(filePath);
    }
}