package com.weather.fileservice.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class FileService {

    @Value("${weather.file.base-path:src/main/resources/weather-data}")
    private String basePath;

    private final AtomicLong batchCounter = new AtomicLong(1);

    public void cleanupOldProcessedFiles(int maxFiles) throws IOException {
        Path processedDir = Paths.get(basePath).resolve("processed");
        if (!Files.exists(processedDir))
            return;

        try (var stream = Files.list(processedDir)) {
            List<Path> files = stream
                    .filter(Files::isRegularFile)
                    .sorted((a, b) -> {
                        try {
                            return Files.getLastModifiedTime(b).compareTo(Files.getLastModifiedTime(a));
                        } catch (IOException e) {
                            return 0;
                        }
                    })
                    .toList();

            if (files.size() > maxFiles) {
                for (int i = maxFiles; i < files.size(); i++) {
                    Files.deleteIfExists(files.get(i));
                }
            }
        }
    }

    public Path moveCurrentToProcessing() throws IOException {
        Path baseDir = Paths.get(basePath);
        Files.createDirectories(baseDir);

        // Find the oldest weather_export_*.txt file
        try (var stream = Files.list(baseDir)) {
            List<Path> weatherFiles = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith("weather_export_")
                            && p.getFileName().toString().endsWith(".txt"))
                    .sorted((a, b) -> {
                        try {
                            return Files.getLastModifiedTime(a).compareTo(Files.getLastModifiedTime(b));
                        } catch (IOException e) {
                            return 0;
                        }
                    })
                    .toList();

            if (!weatherFiles.isEmpty()) {
                Path oldestFile = weatherFiles.get(0);
                if (Files.size(oldestFile) > 0) {
                    Path processingFile = baseDir.resolve("processing.txt");
                    Files.move(oldestFile, processingFile, StandardCopyOption.REPLACE_EXISTING);
                    return processingFile;
                }
            }
        }

        return null;
    }

    public void moveProcessingToProcessed() throws IOException {
        Path baseDir = Paths.get(basePath);
        Path processedDir = baseDir.resolve("processed");
        Files.createDirectories(processedDir);

        Path processingFile = baseDir.resolve("processing.txt");
        Path processedFile = processedDir.resolve("batch-" +
                String.format("%03d", batchCounter.getAndIncrement()) + ".txt");

        if (Files.exists(processingFile)) {
            Files.move(processingFile, processedFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public List<String> readProcessingFile() throws IOException {
        Path processingFile = Paths.get(basePath).resolve("processing.txt");
        if (Files.exists(processingFile)) {
            return Files.readAllLines(processingFile);
        }
        return List.of();
    }
}