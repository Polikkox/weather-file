package com.weather.fileservice.service;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.weather.fileservice.model.WeatherRecord;
import com.weather.fileservice.repository.WeatherRecordRepository;

@Service
public class MongoSchedulerService {

    private static final Logger logger = LoggerFactory.getLogger(MongoSchedulerService.class);
    private final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private FileService fileService;

    @Autowired
    private WeatherRecordRepository weatherRecordRepository;

    private static final Pattern WEATHER_PATTERN = Pattern.compile(
        "^City: ([^,]+), Temperature: ([\\d.-]+)°C, Date: (\\d{4}-\\d{2}-\\d{2})$"
    );

//    @Scheduled(fixedRate = 600000) // 10 minutes = 600,000 milliseconds
    @Scheduled(fixedRate = 5000) // 5s
    public void processWeatherFiles() {
        logger.info("Starting scheduled weather file processing at {}", LocalDateTime.now().format(formatter));

        try {
            // Step 1: Move current.txt to processing.txt (atomic)
            Path processingFile = fileService.moveCurrentToProcessing();

            if (processingFile == null) {
                logger.info("No current file to process or file is empty");
                return;
            }

            // Step 2: Read processing.txt
            List<String> lines = fileService.readProcessingFile();
            logger.info("Found {} lines in file", lines.size());

            // Step 3: Process each line (skip header lines)
            int processedCount = 0;
            for (String line : lines) {
                // Skip empty lines and header lines
                if (line != null && !line.trim().isEmpty()
                    && !line.startsWith("Weather Data Export")
                    && !line.startsWith("==========")) {
                    processWeatherRecord(line);
                    processedCount++;
                }
            }
            logger.info("Processed {} weather records", processedCount);

            // Step 4: Move processing.txt to processed/batch-XXX.txt
            fileService.moveProcessingToProcessed();
            logger.info("Successfully processed {} records and moved file to processed folder", lines.size());

            // Step 5: Cleanup old processed files (keep only last 10 batches)
            fileService.cleanupOldProcessedFiles(10);

        } catch (IOException e) {
            logger.error("Error processing weather files: {}", e.getMessage(), e);
        } catch (Exception e) {
            logger.error("Unexpected error during weather file processing: {}", e.getMessage(), e);
        }
    }

    private void processWeatherRecord(String line) {
        try {
            if (line == null || line.trim().isEmpty()) {
                return;
            }

            Matcher matcher = WEATHER_PATTERN.matcher(line.trim());
            if (!matcher.matches()) {
                logger.warn("Line does not match expected pattern: {}", line);
                return;
            }

            String city = matcher.group(1).trim();
            Double temperature = Double.parseDouble(matcher.group(2));
            LocalDate date = LocalDate.parse(matcher.group(3));
            LocalDateTime recordedAt = LocalDateTime.now();

            WeatherRecord record = new WeatherRecord(city, temperature, date, recordedAt);

            WeatherRecord savedRecord = weatherRecordRepository.save(record);
            logger.debug("Saved weather record to MongoDB with ID: {}", savedRecord.getId());

        } catch (Exception e) {
            logger.error("Error processing weather record '{}': {}", line, e.getMessage());
        }
    }

    public long getDocumentCount() {
        return weatherRecordRepository.count();
    }

    // Manual trigger for testing
    public void triggerManualProcessing() {
        logger.info("Manual processing triggered");
        processWeatherFiles();
    }
}