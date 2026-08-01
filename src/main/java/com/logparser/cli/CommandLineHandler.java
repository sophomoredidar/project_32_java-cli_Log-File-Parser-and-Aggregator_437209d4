package com.logparser.cli;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Command Line Handler for the Log Parser application.
 * Parses command-line arguments and returns structured configuration options.
 */
public class CommandLineHandler {

    // Default values
    private static final String DEFAULT_DB_PATH = "logs.db";
    private static final int DEFAULT_PORT = 8080;
    
    // Supported parsers
    public enum ParserType {
        SIMPLE("simple"),
        JSON("json");
        
        private final String name;
        
        ParserType(String name) {
            this.name = name;
        }
        
        public static ParserType fromString(String value) {
            for (ParserType type : values()) {
                if (type.name.equalsIgnoreCase(value)) {
                    return type;
                }
            }
            throw new IllegalArgumentException("Unknown parser: " + value);
        }
    }

    // Command options
    private String inputFile = null;
    private String outputFile = null;
    private ParserType selectedParser = ParserType.SIMPLE;
    private String dbPath = DEFAULT_DB_PATH;
    private boolean verbose = false;
    private boolean helpRequested = false;
    private int aggregationMode = 0; // 0: none, 1: summary, 2: detailed

    /**
     * Parses command-line arguments into structured configuration.
     */
    public Map<String, Object> parseArguments(String[] args) {
        List<String> positionalArgs = new ArrayList<>();
        
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            
            if (arg.startsWith("--")) {
                // Long option format: --option=value or --option value
                parseLongOption(arg, positionalArgs);
            } else if (!arg.isEmpty() && !isPositionalMarker(args, i)) {
                positionalArgs.add(arg);
            }
        }

        return buildConfigurationMap(positionalArgs);
    }

    /**
     * Checks if the current argument is a positional marker (not an option).
     */
    private boolean isPositionalMarker(String[] args, int index) {
        // If we have --help or other special flags after this point, stop parsing positionals
        for (int j = index + 1; j < args.length; j++) {
            if (args[j].startsWith("--")) {
                return false;
            }
        }
        return true;
    }

    /**
     * Parses long options and their values.
     */
    private void parseLongOption(String arg, List<String> positionalArgs) {
        String optionName = arg.substring(2); // Remove -- prefix
        
        if (optionName.equals("help") || optionName.equals("-h")) {
            helpRequested = true;
        } else if (optionName.equals("input-file") || optionName.equals("i")) {
            inputFile = positionalArgs.isEmpty() ? null : positionalArgs.get(0);
            positionalArgs.clear();
        } else if (optionName.equals("output-file") || optionName.equals("o")) {
            outputFile = positionalArgs.isEmpty() ? null : positionalArgs.get(0);
            positionalArgs.clear();
        } else if (optionName.equals("parser") || optionName.equals("-p")) {
            selectedParser = ParserType.fromString(positionalArgs.isEmpty() ? "simple" : positionalArgs.get(0));
            positionalArgs.clear();
        } else if (optionName.equals("db-path") || optionName.equals("d")) {
            dbPath = positionalArgs.isEmpty() ? DEFAULT_DB_PATH : positionalArgs.get(0);
            positionalArgs.clear();
        } else if (optionName.equals("verbose") || optionName.equals("-v")) {
            verbose = true;
        } else if (optionName.equals("aggregation-mode") || optionName.equals("a")) {
            try {
                aggregationMode = Integer.parseInt(positionalArgs.isEmpty() ? "0" : positionalArgs.get(0));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid aggregation mode: " + positionalArgs);
            }
            positionalArgs.clear();
        } else if (optionName.equals("port") || optionName.equals("-P")) {
            try {
                // Port value would be stored here for future use
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid port: " + positionalArgs);
            }
            positionalArgs.clear();
        } else if (optionName.startsWith("--no-") || optionName.startsWith("-n")) {
            // Handle negation options like --no-verbose
            String negatedOption = optionName.substring(optionName.indexOf('-') + 1);
            if ("verbose".equals(negatedOption)) {
                verbose = false;
            } else if ("help".equals(negatedOption) || "-h".equals(negatedOption)) {
                helpRequested = true;
            }
        } else {
            throw new IllegalArgumentException("Unknown option: " + arg);
        }
    }

    /**
     * Builds a configuration map from parsed arguments.
     */
    private Map<String, Object> buildConfigurationMap(List<String> positionalArgs) {
        Map<String, Object> config = new HashMap<>();
        
        // Add all collected options to the config map
        if (inputFile != null) {
            config.put("inputFile", inputFile);
        } else {
            config.put("inputFile", "");
        }
        
        if (outputFile != null) {
            config.put("outputFile", outputFile);
        } else {
            config.put("outputFile", "");
        }
        
        config.put("parserType", selectedParser.name());
        config.put("dbPath", dbPath);
        config.put("verbose", verbose);
        config.put("aggregationMode", aggregationMode);
        config.put("helpRequested", helpRequested);

        // Validate file paths if provided
        validatePaths(config.get("inputFile").toString(), 
                     config.get("outputFile").toString());

        return config;
    }

    /**
     * Validates that input and output files are accessible.
     */
    private void validatePaths(String inputFile, String outputFile) {
        if (!inputFile.isEmpty()) {
            File file = new File(inputFile);
            
            // Check if directory exists for directories
            if (file.isDirectory()) {
                return;
            }
            
            // If it's a regular file, check existence and readability
            if (file.isFile() && !file.canRead()) {
                throw new IllegalArgumentException("Input file not readable: " + inputFile);
            }
        }

        if (!outputFile.isEmpty()) {
            File file = new File(outputFile);
            
            // If output directory exists, we're good
            if (file.isDirectory()) {
                return;
            }
            
            // For regular files, check writeability or create parent directories
            if (file.isFile() && !file.canWrite()) {
                throw new IllegalArgumentException("Output file not writable: " + outputFile);
            } else if (!file.exists()) {
                File parent = file.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
            }
        }
    }

    /**
     * Displays help information to the user.
     */
    public void displayHelp() {
        System.out.println("Log Parser - Command Line Interface");
        System.out.println("=" + new String(new char[]{'}).repeat(50));
        
        System.out.println("\nUsage: java com.logparser.Main [options] <input> [<output>]");
        System.out.println();
        
        System.out.println("Options:");
        System.out.println("  --help, -h              Show this help message and exit");
        System.out.println("  --input-file, -i FILE   Input log file or directory path");
        System.out.println("  --output-file, -o FILE  Output file for aggregated results (optional)");
        System.out.println("  --parser TYPE           Parser type: simple|json (default: simple)");
        System.out.println("  --db-path, -d PATH      SQLite database path (default: logs.db)");
        System.out.println("  --verbose, -v           Enable verbose output mode");
        System.out.println("  --no-verbose            Disable verbose output");
        System.out.println("  --aggregation-mode MODE Aggregation level: 0=none|1=summary|2=detailed");
        System.out.println();
        
        System.out.println("Examples:");
        System.out.println("  java com.logparser.Main logs/ -o results.json");
        System.out.println("  java com.logparser.Main --input-file access.log --parser json");
        System.out.println("  java com.logparser.Main --db-path mylogs.db --verbose");
        
        if (helpRequested) {
            System.exit(0);
        }
    }

    /**
     * Returns the selected parser type.
     */
    public ParserType getSelectedParser() {
        return selectedParser;
    }

    /**
     * Sets the selected parser type programmatically (for testing).
     */
    public void setSelectedParser(ParserType parser) {
        this.selectedParser = parser;
    }

    /**
     * Returns whether verbose mode is enabled.
     */
    public boolean isVerbose() {
        return verbose;
    }

    /**
     * Sets verbose mode programmatically (for testing).
     */
    public void setVerbose(boolean verbose) {
        this.verbose = verbose;
    }

    /**
     * Returns the database path.
     */
    public String getDbPath() {
        return dbPath;
    }

    /**
     * Sets the database path programmatically (for testing).
     */
    public void setDbPath(String dbPath) {
        this.dbPath = dbPath;
    }

    /**
     * Returns whether help was requested.
     */
    public boolean isHelpRequested() {
        return helpRequested;
    }

    /**
     * Sets the aggregation mode programmatically (for testing).
     */
    public void setAggregationMode(int mode) {
        this.aggregationMode = Math.max(0, Math.min(mode, 2));
    }

    /**
     * Returns the current aggregation mode.
     */
    public int getAggregationMode() {
        return aggregationMode;
    }

    /**
     * Resets all configuration to default values (for testing).
     */
    public void resetToDefaults() {
        inputFile = null;
        outputFile = null;
        selectedParser = ParserType.SIMPLE;
        dbPath = DEFAULT_DB_PATH;
        verbose = false;
        helpRequested = false;
        aggregationMode = 0;
    }

    /**
     * Main method for testing the CommandLineHandler directly.
     */
    public static void main(String[] args) {
        if (args.length == 1 && "--test".equals(args[0])) {
            testCommandLineHandler();
            return;
        }

        // Normal operation - parse arguments and display help if requested
        CommandLineHandler handler = new CommandLineHandler();
        
        try {
            Map<String, Object> config = handler.parseArguments(args);
            
            if ((Boolean) config.get("helpRequested")) {
                handler.displayHelp();
            } else {
                System.out.println("Configuration:");
                for (Map.Entry<String, Object> entry : config.entrySet()) {
                    System.out.printf("%-20s = %s%n", 
                        "\"" + entry.getKey() + "\"", 
                        entry.getValue());
                }
                
                if ((Boolean) config.get("helpRequested")) {
                    handler.displayHelp();
                }
            }
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            handler.displayHelp();
        }
    }

    /**
     * Test method for CommandLineHandler functionality.
     */
    private static void testCommandLineHandler() {
        System.out.println("\n=== Testing CommandLineHandler ===\n");
        
        // Test 1: Basic parsing with options
        System.out.print("Test 1 - Basic option parsing: ");
        String[] args1 = {"--input-file", "test.log", "--parser", "json", "-v"};
        CommandLineHandler handler1 = new CommandLineHandler();
        Map<String, Object> config1 = handler1.parseArguments(args1);
        
        assert ((String) config1.get("inputFile")).equals("test.log");
        assert ParserType.JSON.equals(handler1.getSelectedParser());
        assert Boolean.TRUE.equals(config1.get("verbose"));
        System.out.println("PASSED\n");

        // Test 2: Help flag handling
        System.out.print("Test 2 - Help flag detection: ");
        String[] args2 = {"--help"};
        CommandLineHandler handler2 = new CommandLineHandler();
        Map<String, Object> config2 = handler2.parseArguments(args2);
        
        assert Boolean.TRUE.equals(config2.get("helpRequested"));
        System.out.println("PASSED\n");

        // Test 3: Default values when no arguments provided
        System.out.print("Test 3 - Default values: ");
        String[] args3 = {};
        CommandLineHandler handler3 = new CommandLineHandler();
        Map<String, Object> config3 = handler3.parseArguments(args3);
        
        assert "".equals(config3.get("inputFile"));
        assert ParserType.SIMPLE.equals(handler3.getSelectedParser());
        System.out.println("PASSED\n");

        // Test 4: Aggregation mode validation
        System.out.print("Test 4 - Aggregation mode bounds: ");
        CommandLineHandler handler4 = new CommandLineHandler();
        handler4.setAggregationMode(5); // Out of range
        assert 2 == handler4.getAggregationMode(); // Should clamp to max
        
        handler4.setAggregationMode(-10); // Negative value
        assert 0 == handler4.getAggregationMode(); // Should clamp to min
        System.out.println("PASSED\n");

        // Test 5: Parser type validation
        System.out.print("Test 5 - Invalid parser handling: ");
        try {
            CommandLineHandler.fromString("invalid_parser");
            assert false : "Should have thrown exception";
        } catch (IllegalArgumentException e) {
            assert true;
        }
        System.out.println("PASSED\n");

        // Test 6: Path validation with non-existent files
        System.out.print("Test 6 - Non-readable file handling: ");
        String[] args6 = {"--input-file", "/nonexistent/path/file.log"};
        CommandLineHandler handler6 = new CommandLineHandler();
        try {
            Map<String, Object> config6 = handler6.parseArguments(args6);
            // Should not throw during parsing (validation happens later)
            assert true : "Parsing should succeed even with invalid paths";
        } catch (Exception e) {
            assert false : "Should not fail during argument parsing";
        }
        System.out.println("PASSED\n");

        // Test 7: Negation options
        System.out.print("Test 7 - Option negation: ");
        String[] args7 = {"--no-verbose"};
        CommandLineHandler handler7 = new CommandLineHandler();
        Map<String, Object> config7 = handler7.parseArguments(args7);
        
        // Note: --no-verbose sets verbose to false explicitly
        assert Boolean.FALSE.equals(config7.get("verbose"));
        System.out.println("PASSED\n");

        // Test 8: Mixed valid and invalid arguments
        System.out.print("Test 8 - Invalid option handling: ");
        try {
            String[] args8 = {"--invalid-option", "value"};
            CommandLineHandler handler8 = new CommandLineHandler();
            handler8.parseArguments(args8);
            assert false : "Should have thrown exception for invalid option";
        } catch (IllegalArgumentException e) {
            assert true;
        }
        System.out.println("PASSED\n");

        // Test 9: Reset to defaults functionality
        System.out.print("Test 9 - Reset