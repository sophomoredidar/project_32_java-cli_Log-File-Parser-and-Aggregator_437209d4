package com.logparser.parser;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

/**
 * Abstract interface defining the contract for all log parsers in the system.
 * 
 * This interface provides a unified API for parsing various log formats,
 * extracting structured data from raw log lines, and handling different
 * scenarios such as batch processing, validation, and error recovery.
 * 
 * @param <T> The type of parsed log entry returned by parser methods
 */
public interface LogParserInterface<T extends LogEntry> {

    /**
     * Parses a single log line into structured data.
     * 
     * @param line A raw string representing one complete log entry
     * @return Parsed LogEntry object containing extracted fields
     * @throws ParseException if the line cannot be parsed or is malformed
     */
    T parseLine(String line) throws ParseException;

    /**
     * Parses multiple log lines from an input stream.
     * 
     * @param inputStream The source of raw log data
     * @return List of successfully parsed LogEntry objects
     * @throws IOException if reading the input stream fails
     */
    default List<T> parseStream(InputStream inputStream) throws IOException {
        java.util.List<String> lines = new java.util.ArrayList<>();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(inputStream))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty() && !isCommentLine(line)) {
                    lines.add(line);
                }
            }
        }
        
        return parseLines(lines);
    }

    /**
     * Parses a collection of log lines.
     * 
     * @param lines List of raw log strings to be parsed
     * @return List of successfully parsed LogEntry objects
     */
    default List<T> parseLines(List<String> lines) {
        return lines.stream()
                .filter(line -> !line.trim().isEmpty())
                .map(this::parseLine)
                .toList();
    }

    /**
     * Parses a single log line with fallback behavior.
     * 
     * @param line A raw string representing one complete log entry
     * @return Parsed LogEntry object or default/empty entry if parsing fails
     */
    default T parseLineSafe(String line) {
        try {
            return parseLine(line);
        } catch (ParseException e) {
            // Return a safe default for malformed lines
            return createDefaultEntry();
        }
    }

    /**
     * Creates an empty/default LogEntry when parsing fails.
     * 
     * @return A minimal valid LogEntry instance
     */
    default T createDefaultEntry() {
        // Subclasses should implement this to provide appropriate defaults
        return null;
    }

    /**
     * Validates whether a log line conforms to expected format before parsing.
     * 
     * @param line The raw log string to validate
     * @return true if the line appears valid, false otherwise
     */
    default boolean isValidLine(String line) {
        return line != null && !line.trim().isEmpty() && !isCommentLine(line);
    }

    /**
     * Checks if a line is likely a comment or empty and should be skipped.
     * 
     * @param line The raw log string to check
     * @return true if the line appears to be a comment, false otherwise
     */
    default boolean isCommentLine(String line) {
        String trimmed = line.trim();
        
        // Check for common comment prefixes
        return trimmed.isEmpty() || 
               trimmed.startsWith("#") || 
               trimmed.startsWith("//") || 
               trimmed.startsWith("<!--");
    }

    /**
     * Extracts metadata about the parser configuration.
     * 
     * @return Map containing parser metadata (format name, version, etc.)
     */
    default Map<String, String> getMetadata() {
        return java.util.Collections.emptyMap();
    }

    /**
     * Returns the expected log format identifier for this parser.
     * 
     * @return Format identifier string or null if unknown
     */
    default String getFormatIdentifier() {
        return null;
    }

    /**
     * Checks whether a given line matches this parser's expected format.
     * 
     * @param line The raw log string to check
     * @return true if the line appears to match this parser's format, false otherwise
     */
    default boolean matchesFormat(String line) {
        return isValidLine(line);
    }

    /**
     * Gets a human-readable description of what logs this parser handles.
     * 
     * @return Description string or null if not available
     */
    default String getDescription() {
        return "Generic log parser";
    }

    // ============================================================================
    // Exception Hierarchy for Log Parsing Errors
    // ============================================================================

    /**
     * Base exception class for all parsing-related errors.
     */
    public static abstract class ParseException extends RuntimeException {
        
        private final String originalLine;
        
        protected ParseException(String message, String line) {
            super(message);
            this.originalLine = line != null ? truncate(line, 200) : null;
        }

        protected ParseException(String message) {
            super(message);
            this.originalLine = null;
        }

        /**
         * Creates a new exception with the same cause and original line.
         */
        public ParseException wrapWithCause(String line, Throwable cause) {
            return new ParseException(cause.getMessage() + " while parsing: " + 
                                     (line != null ? truncate(line, 100) : ""), line);
        }

        private String truncate(String s, int maxLen) {
            if (s == null || s.length() <= maxLen) {
                return s;
            }
            return s.substring(0, maxLen - 3) + "...";
        }

        public String getOriginalLine() {
            return originalLine;
        }
    }

    /**
     * Exception thrown when a log line has an unexpected format.
     */
    public static class FormatParseException extends ParseException {
        
        protected FormatParseException(String message, String line) {
            super(message, line);
        }

        @Override
        public String toString() {
            return "FormatParseException{" +
                   "message='" + getMessage() + '\'' +
                   ", originalLine='" + getOriginalLine() + '\'' +
                   '}';
        }
    }

    /**
     * Exception thrown when a log line is missing required fields.
     */
    public static class MissingFieldException extends ParseException {
        
        private final String fieldName;
        
        protected MissingFieldException(String message, String field, String line) {
            super(message + " (missing: " + field + ")", line);
            this.fieldName = field;
        }

        @Override
        public String toString() {
            return "MissingFieldException{" +
                   "message='" + getMessage() + '\'' +
                   ", missingField='" + fieldName + '\'' +
                   ", originalLine='" + getOriginalLine() + '\'' +
                   '}';
        }
    }

    /**
     * Exception thrown when a log line contains invalid data types.
     */
    public static class TypeConversionException extends ParseException {
        
        private final String fieldName;
        private final Class<?> expectedType;
        
        protected TypeConversionException(String message, 
                                          String field, 
                                          Class<?> expectedType,
                                          String line) {
            super(message + " (expected: " + expectedType.getSimpleName() + ")", line);
            this.fieldName = field;
            this.expectedType = expectedType;
        }

        @Override
        public String toString() {
            return "TypeConversionException{" +
                   "message='" + getMessage() + '\'' +
                   ", fieldName='" + fieldName + '\'' +
                   ", expectedType=" + expectedType.getSimpleName() +
                   ", originalLine='" + getOriginalLine() + '\'' +
                   '}';
        }
    }

    /**
     * Exception thrown when the log file/stream is corrupted or truncated.
     */
    public static class CorruptLogException extends ParseException {
        
        protected CorruptLogException(String message, String line) {
            super(message, line);
        }

        @Override
        public String toString() {
            return "CorruptLogException{" +
                   "message='" + getMessage() + '\'' +
                   ", originalLine='" + getOriginalLine() + '\'' +
                   '}';
        }
    }

    /**
     * Exception thrown when the log format has changed unexpectedly.
     */
    public static class FormatChangeException extends ParseException {
        
        protected FormatChangeException(String message, String line) {
            super(message, line);
        }

        @Override
        public String toString() {
            return "FormatChangeException{" +
                   "message='" + getMessage() + '\'' +
                   ", originalLine='" + getOriginalLine() + '\'' +
                   '}';
        }
    }

    // ============================================================================
    // Builder Pattern Support for Parser Creation
    // ============================================================================

    /**
     * Builder interface for creating parser instances with configuration.
     */
    public static interface LogParserBuilder<T extends LogEntry> {
        
        /**
         * Sets the log format identifier for this builder.
         */
        LogParserBuilder<T> setFormat(String format);
        
        /**
         * Enables strict mode where unknown formats cause exceptions.
         */
        default LogParserBuilder<T> enableStrictMode(boolean enabled) {
            return this;
        }
        
        /**
         * Sets the maximum number of lines to process before stopping (0 = unlimited).
         */
        default LogParserBuilder<T> setMaxLines(int maxLines) {
            return this;
        }
        
        /**
         * Configures custom field mappings for parsing.
         */
        default LogParserBuilder<T> setFieldMappings(Map<String, String> mappings) {
            return this;
        }
        
        /**
         * Enables verbose logging during parsing operations.
         */
        default LogParserBuilder<T> enableVerbose(boolean enabled) {
            return this;
        }
    }

    // ============================================================================
    // Utility Methods for Parser Implementation
    // ============================================================================

    /**
     * Splits a log line into tokens based on configurable delimiters.
     */
    default java.util.List<String> tokenize(String line, String... delimiters) {
        if (line == null || line.trim().isEmpty()) {
            return new java.util.ArrayList<>();
        }

        // Use regex to split by multiple delimiters
        String pattern = "[" + 
                        java.util.stream.Stream.of(delimiters)
                            .map(c -> c.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")
                             .replace("{", "\\{").replace("}", "\\}")
                             .replace("|", "\\|")
                            .collect(java.util.StringBuilder::new, 
                                     (sb, s) -> sb.append(s), 
                                     java.util.stream.Collectors.joining()) + "]";

        return java.util.Arrays.asList(line.split(pattern));
    }

    /**
     * Extracts a quoted string value from a log line.
     */
    default String extractQuotedValue(String line, String delimiter) {
        if (line == null || !line.contains(delimiter)) {
            return null;
        }

        int startIndex = line.indexOf(delimiter);
        if (startIndex < 0) {
            return null;
        }

        // Find the closing delimiter
        int endIndex = line.indexOf(delimiter, startIndex + 1);
        
        // Handle escaped delimiters within quotes
        while (endIndex > 0 && 
               line.charAt(endIndex - 1) == '\\' && 
               endIndex < line.length()) {
            endIndex++;
        }

        return endIndex >= 0 ? line.substring(startIndex + 1, endIndex).trim() : null;
    }

    /**
     * Extracts a timestamp from a log line based on common patterns.
     */
    default java.time.LocalDateTime extractTimestamp(String line) {
        // Common ISO-8601 pattern: YYYY-MM-DDTHH:mm:ss.SSSZ or with timezone offset
        String isoPattern = "([\\d]{4}-[\\d]{2}-[\\d]{2}T[\\d]{2}:?[\\d]{2}:?[\\d]{2}(\\.\\d{3})?(?:Z|[+-][\\d]{2}:?[\\d]{2})?)";
        
        // Common Apache/Nginx pattern: DD/Mon/YYYY:HH:mm:ss + timezone
        String apachePattern = "(\\d{1,2}/[A-Za-z]{3}/\\d{4}:[\\d]{2}:[\\d]{2}:?[\\d]{2}(?:\\.\\d+)?(?: Z|[+-]\\d{2}:?\\d{2})?)";
        
        // Common syslog pattern: Mon DD HH:mm:ss YYYY or similar variations
        String syslogPattern = "([A-Za-z]{3}\\s+\\d{1,2}[: ]+[\\d]{2}:[\\d]{2}:[\\d]{2}\\s+\\d{4})";

        java.util.regex.Pattern isoRegex = java.util.regex.Pattern.compile(isoPattern);
        java.util.regex.Pattern apacheRegex = java.util.regex.Pattern.compile(apachePattern);
        java.util.regex.Pattern syslogRegex = java.util.regex.Pattern.compile(syslogPattern, 
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CHARACTER_CLASS);

        // Try ISO-8601 first (most common in modern logs)
        java.util.regex.Matcher isoMatcher = isoRegex.matcher(line);
        if (isoMatcher.find()) {
            return parseDateTime(isoMatcher.group(1));
        }

        // Try Apache/Nginx format
        java.util.regex.Matcher apacheMatcher = apacheRegex.matcher(line);
        if (apacheMatcher.find()) {
            return parseDateTime(apacheMatcher.group(1));
        }

        // Try syslog format
        java.util.regex.Matcher syslogMatcher = syslogRegex.matcher(line);
        if (syslogMatcher.find()) {
            String timestampStr = syslogMatcher.group(1).trim();
            
            // Normalize to a standard format for parsing
            try {
                return parseDateTime(timestampStr);
            } catch (Exception e) {
                // If we can't parse the syslog timestamp, fall through
            }
        }

        return null;
    }

    /**
     * Parses various date/time string formats into LocalDateTime.
     */
    default java.time.LocalDateTime parseDateTime(String dateTimeStr) throws ParseException {
        if (dateTimeStr == null || dateTimeStr.trim().isEmpty()) {
            throw new FormatParseException("Empty or null timestamp", dateTimeStr);
        }

        // ISO-8601 format with optional timezone offset
        String[] isoFormats = {
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",  // With milliseconds and timezone
                "yyyy-MM-dd'T'HH:mm:ssXXX",     // Without milliseconds
                "yyyy-MM-dd'T'HH:mm:ssZ"        // Simple Z suffix
        };

        for (String format : isoFormats) {
            try {
                return java.time.LocalDateTime.parse(dateTimeStr, 
                        java.time.format.DateTimeFormatter.ofPattern(format));
            } catch (Exception e) {
                continue;  // Try next format
            }
        }

        // Apache/Nginx combined log format timestamp
        String[] apacheFormats = {
                "dd/MMM/yyyy:HH:mm:ss Z",
                "dd/MMM/yyyy:HH:mm:ss.SSS Z"
        };

        for (String format : apacheFormats) {
            try {
                return java.time.LocalDateTime.parse(dateTimeStr, 
                        java.time.format.DateTimeFormatter.ofPattern(format));
            } catch (Exception e) {
                continue;  // Try next format
            }
        }

        // Syslog timestamp: "Mon DD HH:mm:ss YYYY" or variations
        String[] syslogFormats = {
                "MMM dd HH:mm:ss yyyy",
                "MMM d HH:mm:ss yyyy"
        };

        for (String format : syslogFormats) {
            try {
                return java.time.LocalDateTime.parse(dateTimeStr,