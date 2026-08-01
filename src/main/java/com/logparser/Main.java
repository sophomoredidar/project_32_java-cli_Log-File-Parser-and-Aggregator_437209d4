package com.logparser;

import com.logparser.aggregator.AggregatorService;
import com.logparser.cli.CommandLineHandler;
import com.logparser.config.ConfigModule;
import com.logparser.db.DatabaseManager;
import com.logparser.output.OutputFormatter;
import com.logparser.parser.LogParserInterface;
import com.logparser.parser.SimpleLogParser;

/**
 * Main entry point for the Log File Parser and Aggregator application.
 * Initializes all modules, processes command-line arguments, and orchestrates
 * log parsing, aggregation, database operations, and output formatting.
 */
public class Main {

    private static final String DEFAULT_CONFIG_FILE = "config.properties";
    private static final int MAX_LOG_FILES_TO_PROCESS = 10;
    
    /**
     * Application entry point with main method.
     * @param args Command-line arguments for the application
     */
    public static void main(String[] args) {
        try {
            // Initialize configuration module
            ConfigModule configModule = new ConfigModule(DEFAULT_CONFIG_FILE);
            configModule.loadConfiguration();
            
            // Parse command-line arguments
            CommandLineHandler cliHandler = new CommandLineHandler(args, configModule);
            String command = cliHandler.parseArguments();
            
            if (command == null) {
                System.out.println("No valid command provided. Showing help information.");
                printHelp();
                return;
            }
            
            // Initialize database connection
            DatabaseManager dbManager = new DatabaseManager(configModule.getDatabasePath());
            dbManager.initializeConnection();
            
            // Create appropriate parser based on log file type
            LogParserInterface parser;
            String selectedFormat = cliHandler.getSelectedLogFormat();
            
            if ("json".equalsIgnoreCase(selectedFormat)) {
                parser = new JsonLogParser();
            } else {
                parser = new SimpleLogParser();
            }
            
            // Initialize aggregator service with database manager and output formatter
            AggregatorService aggregatorService = new AggregatorService(
                    dbManager, 
                    OutputFormatter.getInstance(),
                    configModule.getOutputDirectory()
            );
            
            // Execute the selected command
            executeCommand(command, parser, aggregatorService, cliHandler);
            
        } catch (Exception e) {
            System.err.println("Application error: " + e.getMessage());
            if (configModule.isVerbose()) {
                e.printStackTrace();
            } else {
                System.out.println("For detailed information, run with --verbose flag");
            }
            System.exit(1);
        } finally {
            // Cleanup resources
            try {
                DatabaseManager.closeAllConnections();
            } catch (Exception ignored) {
                // Ignore cleanup errors during shutdown
            }
        }
    }

    /**
     * Executes the specified command with appropriate logic.
     */
    private static void executeCommand(String command, 
                                       LogParserInterface parser,
                                       AggregatorService aggregatorService,
                                       CommandLineHandler cliHandler) {
        
        switch (command.toLowerCase()) {
            case "parse":
                parseLogs(parser, aggregatorService, cliHandler);
                break;
                
            case "aggregate":
                aggregateData(aggregatorService, cliHandler);
                break;
                
            case "report":
                generateReport(aggregatorService, cliHandler);
                break;
                
            case "export":
                exportResults(aggregatorService, cliHandler);
                break;
                
            case "stats":
                displayStatistics(aggregatorService, cliHandler);
                break;
                
            default:
                System.out.println("Unknown command: " + command);
                printHelp();
        }
    }

    /**
     * Parses log files from the specified directory.
     */
    private static void parseLogs(LogParserInterface parser, 
                                  AggregatorService aggregatorService,
                                  CommandLineHandler cliHandler) {
        
        String sourceDir = cliHandler.getSourceDirectory();
        if (sourceDir == null || sourceDir.isEmpty()) {
            System.out.println("Please specify a log directory using --dir flag");
            return;
        }
        
        System.out.println("Starting to parse logs from: " + sourceDir);
        
        int filesProcessed = 0;
        long startTime = System.currentTimeMillis();
        
        // Parse all log files in the specified directory
        String[] logFiles = listLogFiles(sourceDir, cliHandler.getFilePatterns());
        
        for (String filePath : logFiles) {
            try {
                parser.parseFile(filePath);
                aggregatorService.addParsedData(parser.getResults(), filePath);
                System.out.println("Processed: " + new java.io.File(filePath).getName());
                filesProcessed++;
                
                // Progress indicator every 10 files
                if (filesProcessed % 10 == 0) {
                    int progress = ((int)((double)filesProcessed / logFiles.length * 100));
                    System.out.print("\rParsing: " + String.format("%3d%%", progress));
                }
            } catch (Exception e) {
                System.err.println("Error processing file: " + filePath);
                if (cliHandler.isVerbose()) {
                    e.printStackTrace();
                }
            }
        }
        
        long endTime = System.currentTimeMillis();
        double durationSeconds = (endTime - startTime) / 1000.0;
        
        // Clear progress indicator and print summary
        System.out.print("\rParsing: ");
        System.out.println(String.format("Completed! Processed %d files in %.2f seconds", 
                                        filesProcessed, durationSeconds));
    }

    /**
     * Aggregates parsed log data into statistical summaries.
     */
    private static void aggregateData(AggregatorService aggregatorService, 
                                      CommandLineHandler cliHandler) {
        
        System.out.println("Starting aggregation process...");
        
        // Aggregate all stored data in the database
        var aggregatedResults = aggregatorService.aggregateAll();
        
        if (aggregatedResults.isEmpty()) {
            System.out.println("No aggregated data found. Run 'parse' command first.");
            return;
        }
        
        OutputFormatter formatter = OutputFormatter.getInstance();
        String formattedOutput = formatter.formatAggregation(aggregatedResults);
        
        // Display aggregation results to console
        System.out.println("\n=== AGGREGATION RESULTS ===");
        System.out.println(formattedOutput);
    }

    /**
     * Generates a detailed report of log analysis.
     */
    private static void generateReport(AggregatorService aggregatorService, 
                                       CommandLineHandler cliHandler) {
        
        String outputDir = cliHandler.getOutputDirectory();
        if (outputDir == null || outputDir.isEmpty()) {
            System.out.println("Please specify an output directory using --out flag");
            return;
        }
        
        // Generate comprehensive report
        var reportData = aggregatorService.generateReport(cliHandler.isVerbose());
        
        String outputPath = outputDir + "/log_report_" 
                + new java.util.Date().getTime() + ".txt";
        
        try {
            OutputFormatter formatter = OutputFormatter.getInstance();
            String formattedContent = formatter.formatReport(reportData);
            
            // Write report to file
            java.io.FileWriter writer = new java.io.FileWriter(outputPath);
            writer.write(formattedContent);
            writer.close();
            
            System.out.println("Report generated successfully: " + outputPath);
        } catch (Exception e) {
            System.err.println("Error generating report: " + e.getMessage());
        }
    }

    /**
     * Exports aggregated results in various formats.
     */
    private static void exportResults(AggregatorService aggregatorService, 
                                      CommandLineHandler cliHandler) {
        
        String format = cliHandler.getExportFormat();
        if (format == null || format.isEmpty()) {
            System.out.println("Please specify an export format using --format flag");
            System.out.println("Supported formats: csv, json, xml");
            return;
        }
        
        var aggregatedData = aggregatorService.aggregateAll();
        
        try {
            String outputPath = cliHandler.getExportPath() 
                    + "/export_" + new java.util.Date().getTime() + "." + format.toLowerCase();
            
            OutputFormatter formatter = OutputFormatter.getInstance();
            String formattedContent;
            
            switch (format.toLowerCase()) {
                case "csv":
                    formattedContent = formatter.formatCSV(aggregatedData);
                    break;
                case "json":
                    formattedContent = formatter.formatJSON(aggregatedData);
                    break;
                case "xml":
                    formattedContent = formatter.formatXML(aggregatedData);
                    break;
                default:
                    System.out.println("Unsupported export format: " + format);
                    return;
            }
            
            java.io.FileWriter writer = new java.io.FileWriter(outputPath);
            writer.write(formattedContent);
            writer.close();
            
            System.out.println("Exported successfully to: " + outputPath);
        } catch (Exception e) {
            System.err.println("Error exporting results: " + e.getMessage());
        }
    }

    /**
     * Displays statistical summary of parsed logs.
     */
    private static void displayStatistics(AggregatorService aggregatorService, 
                                          CommandLineHandler cliHandler) {
        
        var statistics = aggregatorService.getStatistics();
        
        if (statistics.isEmpty()) {
            System.out.println("No statistics available. Run 'parse' command first.");
            return;
        }
        
        OutputFormatter formatter = OutputFormatter.getInstance();
        String formattedStats = formatter.formatStatistics(statistics);
        
        System.out.println(formattedStats);
    }

    /**
     * Lists all log files matching the specified patterns in a directory.
     */
    private static String[] listLogFiles(String dirPath, 
                                         java.util.List<String> patterns) {
        
        if (patterns == null || patterns.isEmpty()) {
            // Default to *.log and *.txt extensions
            return new String[]{"*.log", "*.txt"};
        }
        
        try {
            File directory = new File(dirPath);
            
            if (!directory.exists() || !directory.isDirectory()) {
                System.err.println("Directory does not exist: " + dirPath);
                return new String[0];
            }
            
            java.io.File[] files = directory.listFiles((dir, name) -> {
                for (String pattern : patterns) {
                    if (name.matches(pattern)) {
                        return true;
                    }
                }
                // Also check common log extensions
                String lowerName = name.toLowerCase();
                return lowerName.endsWith(".log") || 
                       lowerName.endsWith(".txt") || 
                       lowerName.endsWith(".json");
            });
            
            if (files == null) {
                return new String[0];
            }
            
            // Sort files by modification time, newest first
            java.util.Arrays.sort(files);
            java.util.Collections.reverse(java.util.Arrays.asList(files));
            
            return java.util.stream.Stream.of(files)
                    .map(File::getName)
                    .toArray(String[]::new);
                    
        } catch (Exception e) {
            System.err.println("Error listing files: " + e.getMessage());
            return new String[0];
        }
    }

    /**
     * Prints help information for the application.
     */
    private static void printHelp() {
        OutputFormatter formatter = OutputFormatter.getInstance();
        
        System.out.println("=== Log File Parser and Aggregator ===");
        System.out.println("\nUsage: java com.logparser.Main [options] <command>");
        System.out.println("\nCommands:");
        System.out.println("  parse      Parse log files from specified directory");
        System.out.println("  aggregate  Aggregate all parsed data into summaries");
        System.out.println("  report     Generate detailed analysis report");
        System.out.println("  export     Export results in CSV, JSON, or XML format");
        System.out.println("  stats      Display statistical summary of logs");
        System.out.println("\nOptions:");
        System.out.println("  --dir <path>    Source directory for log files (default: current dir)");
        System.out.println("  --out <path>    Output directory for reports and exports");
        System.out.println("  --format <type> Log format: simple or json");
        System.out.println("  --verbose       Enable detailed output mode");
        System.out.println("  --help          Display this help message");
        System.out.println("\nExamples:");
        System.out.println("  java com.logparser.Main parse --dir ./logs/");
        System.out.println("  java com.logparser.Main aggregate --out ./reports/");
        System.out.println("  java com.logparser.Main report --format json");
    }

    /**
     * Closes all database connections and resources.
     */
    public static void closeAllConnections() {
        try {
            DatabaseManager.closeAllConnections();
        } catch (Exception e) {
            // Ignore errors during shutdown
        }
    }
}