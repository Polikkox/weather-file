package com.weather.fileservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FileServiceTest {

    private FileService fileService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        fileService = new FileService();
        ReflectionTestUtils.setField(fileService, "basePath", tempDir.toString());
    }

    @Test
    void cleanupOldProcessedFiles_shouldDeleteFilesExceedingMaxLimit() throws IOException, InterruptedException {
        Path processedDir = tempDir.resolve("processed");
        Files.createDirectories(processedDir);

        // Create 5 test files
        for (int i = 1; i <= 5; i++) {
            Path file = processedDir.resolve("batch-00" + i + ".txt");
            Files.writeString(file, "content " + i);
            Thread.sleep(10); // Ensure different modification times
        }

        fileService.cleanupOldProcessedFiles(3);

        try (var stream = Files.list(processedDir)) {
            long count = stream.filter(Files::isRegularFile).count();
            assertEquals(3, count);
        }
    }

    @Test
    void cleanupOldProcessedFiles_shouldKeepNewestFiles() throws IOException, InterruptedException {
        Path processedDir = tempDir.resolve("processed");
        Files.createDirectories(processedDir);

        Path oldFile = processedDir.resolve("batch-001.txt");
        Files.writeString(oldFile, "old content");
        Thread.sleep(50);

        Path newFile = processedDir.resolve("batch-002.txt");
        Files.writeString(newFile, "new content");

        fileService.cleanupOldProcessedFiles(1);

        assertFalse(Files.exists(oldFile));
        assertTrue(Files.exists(newFile));
    }

    @Test
    void cleanupOldProcessedFiles_shouldDoNothingIfProcessedDirNotExists() throws IOException {
        assertDoesNotThrow(() -> fileService.cleanupOldProcessedFiles(5));
    }

    @Test
    void cleanupOldProcessedFiles_shouldDoNothingIfFilesLessThanMax() throws IOException {
        Path processedDir = tempDir.resolve("processed");
        Files.createDirectories(processedDir);

        Path file = processedDir.resolve("batch-001.txt");
        Files.writeString(file, "content");

        fileService.cleanupOldProcessedFiles(5);

        assertTrue(Files.exists(file));
    }

    @Test
    void moveCurrentToProcessing_shouldMoveOldestWeatherFile() throws IOException, InterruptedException {
        Path weatherFile1 = tempDir.resolve("weather_export_001.txt");
        Files.writeString(weatherFile1, "data1");
        Thread.sleep(50);

        Path weatherFile2 = tempDir.resolve("weather_export_002.txt");
        Files.writeString(weatherFile2, "data2");

        Path result = fileService.moveCurrentToProcessing();

        assertNotNull(result);
        assertEquals("processing.txt", result.getFileName().toString());
        assertTrue(Files.exists(result));
        assertEquals("data1", Files.readString(result));
        assertFalse(Files.exists(weatherFile1));
        assertTrue(Files.exists(weatherFile2));
    }

    @Test
    void moveCurrentToProcessing_shouldReturnNullIfNoWeatherFiles() throws IOException {
        Path result = fileService.moveCurrentToProcessing();
        assertNull(result);
    }

    @Test
    void moveCurrentToProcessing_shouldSkipEmptyFiles() throws IOException, InterruptedException {
        Path emptyFile = tempDir.resolve("weather_export_001.txt");
        Files.createFile(emptyFile);
        Thread.sleep(50);

        Path validFile = tempDir.resolve("weather_export_002.txt");
        Files.writeString(validFile, "data");

        Path result = fileService.moveCurrentToProcessing();

        assertNull(result);
        assertTrue(Files.exists(emptyFile));
        assertTrue(Files.exists(validFile));
    }

    @Test
    void moveCurrentToProcessing_shouldIgnoreNonWeatherFiles() throws IOException {
        Path otherFile = tempDir.resolve("other_file.txt");
        Files.writeString(otherFile, "other data");

        Path result = fileService.moveCurrentToProcessing();

        assertNull(result);
        assertTrue(Files.exists(otherFile));
    }

    @Test
    void moveCurrentToProcessing_shouldReplaceExistingProcessingFile() throws IOException {
        Path existingProcessing = tempDir.resolve("processing.txt");
        Files.writeString(existingProcessing, "old data");

        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        Files.writeString(weatherFile, "new data");

        Path result = fileService.moveCurrentToProcessing();

        assertNotNull(result);
        assertEquals("new data", Files.readString(result));
    }

    @Test
    void moveProcessingToProcessed_shouldMoveFileWithIncrementingCounter() throws IOException {
        Path processingFile = tempDir.resolve("processing.txt");
        Files.writeString(processingFile, "processing data");

        fileService.moveProcessingToProcessed();

        Path processedDir = tempDir.resolve("processed");
        assertTrue(Files.exists(processedDir));

        Path processedFile = processedDir.resolve("batch-001.txt");
        assertTrue(Files.exists(processedFile));
        assertEquals("processing data", Files.readString(processedFile));
        assertFalse(Files.exists(processingFile));
    }

    @Test
    void moveProcessingToProcessed_shouldIncrementBatchCounter() throws IOException {
        Path processingFile = tempDir.resolve("processing.txt");

        // First move
        Files.writeString(processingFile, "data1");
        fileService.moveProcessingToProcessed();

        Path batch1 = tempDir.resolve("processed").resolve("batch-001.txt");
        assertTrue(Files.exists(batch1));

        // Second move
        Files.writeString(processingFile, "data2");
        fileService.moveProcessingToProcessed();

        Path batch2 = tempDir.resolve("processed").resolve("batch-002.txt");
        assertTrue(Files.exists(batch2));
        assertTrue(Files.exists(batch1));
    }

    @Test
    void moveProcessingToProcessed_shouldDoNothingIfProcessingFileNotExists() throws IOException {
        assertDoesNotThrow(() -> fileService.moveProcessingToProcessed());
    }

    @Test
    void readProcessingFile_shouldReturnLinesFromProcessingFile() throws IOException {
        Path processingFile = tempDir.resolve("processing.txt");
        Files.writeString(processingFile, "line1\nline2\nline3");

        List<String> lines = fileService.readProcessingFile();

        assertEquals(3, lines.size());
        assertEquals("line1", lines.get(0));
        assertEquals("line2", lines.get(1));
        assertEquals("line3", lines.get(2));
    }

    @Test
    void readProcessingFile_shouldReturnEmptyListIfFileNotExists() throws IOException {
        List<String> lines = fileService.readProcessingFile();
        assertTrue(lines.isEmpty());
    }

    @Test
    void readProcessingFile_shouldHandleEmptyFile() throws IOException {
        Path processingFile = tempDir.resolve("processing.txt");
        Files.writeString(processingFile, "");

        List<String> lines = fileService.readProcessingFile();

        assertEquals(0, lines.size());
    }
}