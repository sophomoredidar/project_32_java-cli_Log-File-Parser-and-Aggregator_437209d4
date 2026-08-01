package com.logparser;

import java.io.*;
import java.nio.file.*;
import java.util.Properties;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Configuration loading and management module for Log File Parser application.
 * Supports multiple configuration sources with priority order:
 * 1. Default embedded properties
 * 2. User-provided config file (config.properties)
 * 3. Environment variables
 * 4. Command-line arguments
 */
public class ConfigModule {

    private static final String DEFAULT_CONFIG_FILE = "config.properties";
    private static final String APP_NAME = "LogParserApp";
    
    // Default configuration values
    private static final Properties DEFAULT_PROPERTIES = new Properties();
    
    // Configuration categories with their default values and validators
    private Map<String, ConfigCategory> configCategories;
    private Properties loadedProperties;
    private boolean initialized = false;

    /**
     * Represents a category of configuration settings.
     */
    public static class ConfigCategory {
        private String name;
        private Pattern validatorPattern;
        private Object defaultValue;
        
        public ConfigCategory(String name, Object defaultValue) {
            this.name = name;
            this.defaultValue = defaultValue;
        }

        public void setValidator(Pattern pattern) {
            this.validatorPattern = pattern;
        }

        public Pattern getValidator() {
            return validatorPattern;
        }

        public Object getDefault() {
            return defaultValue;
        }

        public String getName() {
            return name;
        }
    }

    /**
     * Configuration option wrapper for validation and access.
     */
    private static class ConfigOption<T> {
        private final T value;
        private final Pattern validator;
        
        public ConfigOption(T value, Pattern validator) {
            this.value = value;
            this.validator = validator;
        }

        public T getValue() { return value; }
        public boolean isValid() { 
            if (validator == null) return true;
            return validator.matcher(String.valueOf(value)).matches();
        }
    }

    /**
     * Initialize default configuration categories and values.
     */
    private void initializeDefaults() {
        configCategories = new HashMap<>();
        
        // File paths category
        ConfigCategory filePaths = new ConfigCategory("file_paths", null);
        filePaths.setValidator(Pattern.compile("^\\S+$"));
        DEFAULT_PROPERTIES.setProperty("input.log.path", "logs/app.log");
        DEFAULT_PROPERTIES.setProperty("output.report.path", "reports/summary.txt");

        // Database category
        ConfigCategory database = new ConfigCategory("database", null);
        database.setValidator(null);
        DEFAULT_PROPERTIES.setProperty("db.type", "sqlite");
        DEFAULT_PROPERTIES.setProperty("db.path", "./logs/parser.db");

        // Performance category
        ConfigCategory performance = new ConfigCategory("performance", null);
        filePaths.setValidator(Pattern.compile("^\\d+$"));
        DEFAULT_PROPERTIES.setProperty("buffer.size", "1024");
        DEFAULT_PROPERTIES.setProperty("max.connections", "50");

        configCategories.put("file_paths", filePaths);
        configCategories.put("database", database);
        configCategories.put("performance", performance);
    }

    /**
     * Load configuration from default embedded properties.
     */
    private void loadDefaultProperties() {
        if (DEFAULT_PROPERTIES.isEmpty()) {
            DEFAULT_PROPERTIES.setProperty("input.log.path", "logs/app.log");
            DEFAULT_PROPERTIES.setProperty("output.report.path", "reports/summary.txt");
            DEFAULT_PROPERTIES.setProperty("db.type", "sqlite");
            DEFAULT_PROPERTIES.setProperty("db.path", "./logs/parser.db");
            DEFAULT_PROPERTIES.setProperty("buffer.size", "1024");
            DEFAULT_PROPERTIES.setProperty("max.connections", "50");
        }
    }

    /**
     * Load configuration from user-provided properties file.
     */
    private void loadUserProperties() throws IOException {
        Path configPath = Paths.get(DEFAULT_CONFIG_FILE);
        
        if (!Files.exists(configPath)) {
            return; // No user config, use defaults
        }

        Properties userProps = new Properties();
        try (InputStream inputStream = Files.newInputStream(configPath)) {
            userProps.load(inputStream);
            
            for (String key : DEFAULT_PROPERTIES.stringPropertyNames()) {
                String defaultValue = DEFAULT_PROPERTIES.getProperty(key);
                if (!userProps.containsKey(key) && !Files.isWritable(configPath.getParent())) {
                    // Cannot write to config, keep default value
                    continue;
                }
                
                Object newValue = userProps.get(key);
                if (newValue != null) {
                    String oldValue = DEFAULT_PROPERTIES.getProperty(key);
                    
                    // Apply validation for string values
                    if (oldValue instanceof String && key.contains("path")) {
                        Pattern validator = configCategories.values()
                            .stream().filter(c -> c.getName().equals(key.split("\\.")[0]))
                            .findFirst()
                            .map(ConfigCategory::getValidator)
                            .orElse(null);
                        
                        if (validator != null && !validator.matcher(newValue.toString()).matches()) {
                            // Invalid value, revert to default or skip
                            continue;
                        }
                    }
                    
                    DEFAULT_PROPERTIES.setProperty(key, newValue.toString());
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not load user configuration file");
        }
    }

    /**
     * Load environment variable overrides.
     */
    private void loadEnvironmentOverrides() {
        String[] envPrefixes = {"LOGPARSER_", "APP_"};
        
        for (String prefix : envPrefixes) {
            for (Map.Entry<String, String> entry : DEFAULT_PROPERTIES.entrySet()) {
                if (!entry.getKey().startsWith(prefix)) continue;
                
                String keyName = entry.getKey();
                String envKey = prefix + keyName.toUpperCase()
                    .replace('.', '_').replace('-', '_');
                
                String envValue = System.getenv(envKey);
                if (envValue != null && !envValue.isEmpty()) {
                    DEFAULT_PROPERTIES.setProperty(keyName, envValue);
                }
            }
        }
    }

    /**
     * Apply command-line argument overrides.
     */
    public void applyCommandLineOverrides(String... args) {
        for (int i = 0; i < args.length - 1; i += 2) {
            String key = args[i];
            String value = args[i + 1];
            
            if (!key.startsWith("--")) continue;
            
            // Parse and apply the argument
            String[] parts = key.substring(2).split("=");
            String configKey = parts[0].trim();
            String argValue = parts.length > 1 ? parts[1] : value;
            
            if (DEFAULT_PROPERTIES.containsKey(configKey)) {
                DEFAULT_PROPERTIES.setProperty(configKey, argValue);
            } else {
                // Unknown key - might be a new configuration option
                System.err.println("Warning: Unknown configuration key ignored: " + configKey);
            }
        }
    }

    /**
     * Initialize the configuration module with all sources.
     */
    public void initialize() throws IOException {
        if (initialized) return;
        
        // Load in priority order
        loadDefaultProperties();
        loadUserProperties();
        loadEnvironmentOverrides();
        
        initialized = true;
    }

    /**
     * Get a configuration property value.
     */
    public String getProperty(String key, String defaultValue) {
        return DEFAULT_PROPERTIES.getProperty(key, defaultValue);
    }

    /**
     * Check if a configuration option exists.
     */
    public boolean hasProperty(String key) {
        return DEFAULT_PROPERTIES.containsKey(key);
    }

    /**
     * Get all loaded properties as a map.
     */
    public Properties getAllProperties() {
        return (Properties) DEFAULT_PROPERTIES.clone();
    }

    /**
     * Save current configuration to file.
     */
    public void saveConfiguration(Path outputPath) throws IOException {
        if (!Files.exists(outputPath.getParent())) {
            Files.createDirectories(outputPath.getParent());
        }
        
        try (OutputStream outputStream = Files.newOutputStream(outputPath)) {
            DEFAULT_PROPERTIES.store(outputStream, "Log Parser Configuration");
        }
    }

    /**
     * Reset configuration to defaults.
     */
    public void resetToDefaults() throws IOException {
        if (!initialized) initialize();
        
        // Create default config file if it doesn't exist and is writable
        Path defaultConfig = Paths.get(DEFAULT_CONFIG_FILE);
        if (Files.notExists(defaultConfig)) {
            saveConfiguration(defaultConfig);
        }
    }

    /**
     * Get the application name from configuration.
     */
    public String getApplicationName() {
        return APP_NAME;
    }

    /**
     * Validate current configuration and report issues.
     */
    public void validateConfiguration() {
        System.out.println("=== Configuration Validation Report ===");
        
        for (Map.Entry<String, Object> entry : DEFAULT_PROPERTIES.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue().toString();
            
            // Check if path values exist and are accessible
            if (key.contains(".path")) {
                Path testPath = Paths.get(value);
                
                boolean exists = Files.exists(testPath);
                boolean writable = Files.isWritable(testPath.getParent());
                
                String status;
                if (!exists) {
                    status = "NOT EXISTS";
                } else if (writable) {
                    status = "OK";
                } else {
                    status = "READ-ONLY";
                }
                
                System.out.printf("%s: %s [%s]%n", key, value, status);
            }
        }
        
        // Check database path specifically
        String dbPath = getProperty("db.path", "");
        if (!dbPath.isEmpty()) {
            Path dbFile = Paths.get(dbPath);
            
            boolean exists = Files.exists(dbFile);
            long size = 0;
            try {
                size = Files.size(dbFile);
            } catch (IOException e) {}
            
            System.out.printf("Database: %s [exists=%b, size=%d bytes]%n", 
                             dbPath, exists, size);
        }
        
        // Check buffer configuration
        String bufferSize = getProperty("buffer.size", "0");
        try {
            int parsedSize = Integer.parseInt(bufferSize);
            System.out.printf("Buffer Size: %s [valid=%b]%n", bufferSize, 
                             parsedSize > 0 && parsedSize <= 1048576); // Max 1MB
        } catch (NumberFormatException e) {
            System.out.println("Buffer Size: " + bufferSize + "[INVALID]");
        }
    }

    /**
     * Get a formatted configuration summary for display.
     */
    public String getConfigurationSummary() {
        StringBuilder sb = new StringBuilder();
        
        sb.append(String.format("%-30s %s%n", "Key", "Value"));
        sb.append("------------------------------------------------------------------------%n");
        
        for (Map.Entry<String, Object> entry : DEFAULT_PROPERTIES.entrySet()) {
            String key = entry.getKey().replace('.', ' ');
            String value = entry.getValue() != null ? 
                entry.getValue().toString() : "(null)";
            
            // Truncate long values
            if (value.length() > 50) {
                value = value.substring(0, 47) + "...";
            }
            
            sb.append(String.format("%-30s %s%n", key, value));
        }
        
        return sb.toString();
    }

    /**
     * Main entry point for testing configuration module.
     */
    public static void main(String[] args) {
        ConfigModule config = new ConfigModule();
        
        try {
            System.out.println("Initializing Configuration Module...\n");
            
            // Initialize with all sources
            config.initialize();
            
            // Display loaded configuration
            System.out.println(config.getConfigurationSummary());
            
            // Validate configuration
            System.out.println("\n" + config.getConfigurationSummary());
            
        } catch (IOException e) {
            System.err.println("Error initializing configuration: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Singleton accessor for the application instance.
     */
    private static volatile ConfigModule instance;
    
    public static synchronized ConfigModule getInstance() {
        if (instance == null) {
            instance = new ConfigModule();
        }
        return instance;
    }
}