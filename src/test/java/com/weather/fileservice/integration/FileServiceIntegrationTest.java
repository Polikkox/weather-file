package com.weather.fileservice.integration;

import com.weather.fileservice.service.FileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for FileService with Spring Context.
 *
 * These tests verify that FileService works correctly when loaded in Spring Context,
 * testing real file operations without mocking.
 */
@SpringBootTest
class FileServiceIntegrationTest {

    @Autowired
    private FileService fileService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(fileService, "basePath", tempDir.toString());
    }

    @Test
    void shouldInjectFileServiceBeanCorrectly() {
        assertNotNull(fileService);
    }

    @Test
    void shouldMoveWeatherFileToProcessing() throws IOException {
        // Given
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        Files.writeString(weatherFile, "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15");

        // When
        Path processingFile = fileService.moveCurrentToProcessing();

        // Then
        assertNotNull(processingFile);
        assertEquals("processing.txt", processingFile.getFileName().toString());
        assertTrue(Files.exists(processingFile));
        assertFalse(Files.exists(weatherFile));
        assertEquals("City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15", Files.readString(processingFile));
    }

    @Test
    void shouldMoveProcessingFileToProcessed() throws IOException {
        // Given
        Path processingFile = tempDir.resolve("processing.txt");
        Files.writeString(processingFile, "test content");

        // When
        fileService.moveProcessingToProcessed();

        // Then
        assertFalse(Files.exists(processingFile));

        Path processedDir = tempDir.resolve("processed");
        assertTrue(Files.exists(processedDir));

        List<Path> processedFiles = Files.list(processedDir)
                .filter(p -> p.getFileName().toString().startsWith("batch-"))
                .toList();
        assertEquals(1, processedFiles.size());
        assertEquals("test content", Files.readString(processedFiles.get(0)));
    }

    @Test
    void shouldReadProcessingFile() throws IOException {
        // Given
        Path processingFile = tempDir.resolve("processing.txt");
        String content = "Line 1\nLine 2\nLine 3";
        Files.writeString(processingFile, content);

        // When
        List<String> lines = fileService.readProcessingFile();

        // Then
        assertEquals(3, lines.size());
        assertEquals("Line 1", lines.get(0));
        assertEquals("Line 2", lines.get(1));
        assertEquals("Line 3", lines.get(2));
    }

    @Test
    void shouldCleanupOldProcessedFiles() throws IOException, InterruptedException {
        // Given
        Path processedDir = tempDir.resolve("processed");
        Files.createDirectories(processedDir);

        // Create 5 files with different timestamps
        for (int i = 1; i <= 5; i++) {
            Path file = processedDir.resolve("batch-" + String.format("%03d", i) + ".txt");
            Files.writeString(file, "content " + i);
            Thread.sleep(10); // Ensure different timestamps
        }

        // When
        fileService.cleanupOldProcessedFiles(3);

        // Then
        List<Path> remainingFiles = Files.list(processedDir).toList();
        assertEquals(3, remainingFiles.size());
    }

    @Test
    void shouldHandleMultipleWeatherFilesInOrder() throws IOException, InterruptedException {
        // Given - Create 3 weather files
        Path file1 = tempDir.resolve("weather_export_001.txt");
        Files.writeString(file1, "data1");
        Thread.sleep(50);

        Path file2 = tempDir.resolve("weather_export_002.txt");
        Files.writeString(file2, "data2");
        Thread.sleep(50);

        Path file3 = tempDir.resolve("weather_export_003.txt");
        Files.writeString(file3, "data3");

        // When - Process first file
        Path processing1 = fileService.moveCurrentToProcessing();
        assertEquals("data1", Files.readString(processing1));

        // Move to processed and process second
        fileService.moveProcessingToProcessed();
        Path processing2 = fileService.moveCurrentToProcessing();
        assertEquals("data2", Files.readString(processing2));

        // Move to processed and process third
        fileService.moveProcessingToProcessed();
        Path processing3 = fileService.moveCurrentToProcessing();
        assertEquals("data3", Files.readString(processing3));

        // Then
        assertFalse(Files.exists(file1));
        assertFalse(Files.exists(file2));
        assertFalse(Files.exists(file3));

        Path processedDir = tempDir.resolve("processed");
        assertEquals(2, Files.list(processedDir).count());
    }

    @Test
    void shouldSkipEmptyWeatherFiles() throws IOException {
        // Given
        Path emptyFile = tempDir.resolve("weather_export_001.txt");
        Files.createFile(emptyFile);

        Path validFile = tempDir.resolve("weather_export_002.txt");
        Files.writeString(validFile, "data");

        // When
        Path result = fileService.moveCurrentToProcessing();

        // Then - Should skip empty file and return null
        assertNull(result);
        assertTrue(Files.exists(emptyFile)); // Empty file not moved
    }

    @Test
    void shouldCreateDirectoriesWhenNeeded() throws IOException {
        // Given - Fresh temp directory without processed folder
        Path newTempDir = tempDir.resolve("test-subdir");

        ReflectionTestUtils.setField(fileService, "basePath", newTempDir.toString());

        Path weatherFile = newTempDir.resolve("weather_export_001.txt");
        Files.createDirectories(newTempDir);
        Files.writeString(weatherFile, "test");

        // When
        Path processingFile = fileService.moveCurrentToProcessing();
        fileService.moveProcessingToProcessed();

        // Then
        Path processedDir = newTempDir.resolve("processed");
        assertTrue(Files.exists(processedDir));
        assertTrue(Files.isDirectory(processedDir));
    }

    @Test
    void shouldGenerateSequentialBatchNumbers() throws IOException {
        // Given
        Path processingFile = tempDir.resolve("processing.txt");

        // When - Create 3 batches
        for (int i = 1; i <= 3; i++) {
            Files.writeString(processingFile, "batch " + i);
            fileService.moveProcessingToProcessed();
            if (i < 3) {
                Files.createFile(processingFile); // Recreate for next iteration
            }
        }

        // Then
        Path processedDir = tempDir.resolve("processed");
        List<String> filenames = Files.list(processedDir)
                .map(p -> p.getFileName().toString())
                .sorted()
                .toList();

        assertEquals(3, filenames.size());
        assertTrue(filenames.get(0).matches("batch-\\d{3}\\.txt"));
        assertTrue(filenames.get(1).matches("batch-\\d{3}\\.txt"));
        assertTrue(filenames.get(2).matches("batch-\\d{3}\\.txt"));
    }

    @Test
    void shouldReturnEmptyListWhenProcessingFileDoesNotExist() throws IOException {
        // When
        List<String> lines = fileService.readProcessingFile();

        // Then
        assertTrue(lines.isEmpty());
    }

    @Test
    void shouldHandleProcessingFileWithSpecialCharacters() throws IOException {
        // Given
        Path processingFile = tempDir.resolve("processing.txt");
        String content = "City: São Paulo, Temperature: 25.5°C, Date: 2025-01-15\n" +
                        "City: Kraków, Temperature: 12.0°C, Date: 2025-01-15";
        Files.writeString(processingFile, content);

        // When
        List<String> lines = fileService.readProcessingFile();

        // Then
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("São Paulo"));
        assertTrue(lines.get(1).contains("Kraków"));
    }

    @Test
    void shouldHandleVeryLargeProcessingFile() throws IOException {
        // Given
        Path processingFile = tempDir.resolve("processing.txt");
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 10000; i++) {
            content.append("City: City").append(i)
                   .append(", Temperature: 15.5°C, Date: 2025-01-15\n");
        }
        Files.writeString(processingFile, content.toString());

        // When
        List<String> lines = fileService.readProcessingFile();

        // Then
        assertEquals(10000, lines.size());
    }

    @Test
    void shouldPreserveFileContentDuringMove() throws IOException {
        // Given
        String originalContent = "Important weather data\n" +
                                "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15\n" +
                                "City: Krakow, Temperature: 12.0°C, Date: 2025-01-15";

        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        Files.writeString(weatherFile, originalContent);

        // When
        Path processingFile = fileService.moveCurrentToProcessing();
        String processingContent = Files.readString(processingFile);

        fileService.moveProcessingToProcessed();
        Path processedDir = tempDir.resolve("processed");
        Path processedFile = Files.list(processedDir).findFirst().orElseThrow();
        String processedContent = Files.readString(processedFile);

        // Then
        assertEquals(originalContent, processingContent);
        assertEquals(originalContent, processedContent);
    }
}