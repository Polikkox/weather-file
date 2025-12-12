package com.weather.fileservice.integration;

import com.weather.fileservice.model.WeatherRecord;
import com.weather.fileservice.repository.WeatherRecordRepository;
import com.weather.fileservice.service.FileService;
import com.weather.fileservice.service.MongoSchedulerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for the complete weather data processing workflow.
 *
 * These tests verify the entire flow: FileService → MongoSchedulerService → MongoDB
 * without mocking any components except external dependencies.
 */
@SpringBootTest
@Testcontainers
class WeatherProcessingWorkflowIntegrationTest {

    @Container
    static MongoDBContainer mongoDBContainer = new MongoDBContainer(DockerImageName.parse("mongo:7.0"))
            .withExposedPorts(27017);

    @DynamicPropertySource
    static void setProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", mongoDBContainer::getReplicaSetUrl);
    }

    @Autowired
    private MongoSchedulerService mongoSchedulerService;

    @Autowired
    private FileService fileService;

    @Autowired
    private WeatherRecordRepository weatherRecordRepository;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        weatherRecordRepository.deleteAll();
        ReflectionTestUtils.setField(fileService, "basePath", tempDir.toString());
    }

    @AfterEach
    void tearDown() {
        weatherRecordRepository.deleteAll();
    }

    @Test
    void shouldProcessCompleteWorkflowFromFileToDatabase() throws IOException {
        // Given - Create weather export file
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                Weather Data Export
                ==========
                City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15
                City: Krakow, Temperature: 12.0°C, Date: 2025-01-15
                City: Gdansk, Temperature: 10.5°C, Date: 2025-01-16
                """;
        Files.writeString(weatherFile, content);

        // When - Process the file
        mongoSchedulerService.triggerManualProcessing();

        // Then - Verify complete workflow
        // 1. File should be moved to processed
        assertFalse(Files.exists(weatherFile));
        Path processingFile = tempDir.resolve("processing.txt");
        assertFalse(Files.exists(processingFile));

        Path processedDir = tempDir.resolve("processed");
        assertTrue(Files.exists(processedDir));
        assertEquals(1, Files.list(processedDir).count());

        // 2. Data should be in MongoDB
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(3, records.size());

        // 3. Verify each city's data
        WeatherRecord warsaw = weatherRecordRepository.findByCity("Warsaw").get(0);
        assertEquals(15.5, warsaw.getTemperature());
        assertEquals(LocalDate.of(2025, 1, 15), warsaw.getDate());

        WeatherRecord krakow = weatherRecordRepository.findByCity("Krakow").get(0);
        assertEquals(12.0, krakow.getTemperature());

        WeatherRecord gdansk = weatherRecordRepository.findByCity("Gdansk").get(0);
        assertEquals(10.5, gdansk.getTemperature());
        assertEquals(LocalDate.of(2025, 1, 16), gdansk.getDate());
    }

    @Test
    void shouldProcessMultipleFilesSequentially() throws IOException, InterruptedException {
        // Given - Create 3 weather files
        for (int i = 1; i <= 3; i++) {
            Path file = tempDir.resolve("weather_export_" + String.format("%03d", i) + ".txt");
            Files.writeString(file, "City: City" + i + ", Temperature: " + (10 + i) + ".0°C, Date: 2025-01-15");
            Thread.sleep(50); // Ensure different timestamps
        }

        // When - Process all files
        for (int i = 1; i <= 3; i++) {
            mongoSchedulerService.triggerManualProcessing();
        }

        // Then
        assertEquals(3, weatherRecordRepository.count());
        Path processedDir = tempDir.resolve("processed");
        assertEquals(3, Files.list(processedDir).count());

        List<WeatherRecord> city1Records = weatherRecordRepository.findByCity("City1");
        List<WeatherRecord> city2Records = weatherRecordRepository.findByCity("City2");
        List<WeatherRecord> city3Records = weatherRecordRepository.findByCity("City3");

        assertEquals(1, city1Records.size());
        assertEquals(1, city2Records.size());
        assertEquals(1, city3Records.size());
    }

    @Test
    void shouldHandlePartiallyInvalidData() throws IOException {
        // Given - File with mix of valid and invalid data
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15
                Invalid line without proper format
                City: Krakow, Temperature: not-a-number, Date: 2025-01-15
                City: Gdansk, Temperature: 10.5°C, Date: 2025-01-16
                City: Poznan, Temperature: 13.0°C, Date: 2025-99-99
                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then - Only valid records should be saved
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(2, records.size());

        assertTrue(records.stream().anyMatch(r -> "Warsaw".equals(r.getCity())));
        assertTrue(records.stream().anyMatch(r -> "Gdansk".equals(r.getCity())));
        assertFalse(records.stream().anyMatch(r -> "Krakow".equals(r.getCity())));
        assertFalse(records.stream().anyMatch(r -> "Poznan".equals(r.getCity())));
    }

    @Test
    void shouldMaintainDataIntegrityAcrossMultipleBatches() throws IOException {
        // Given - First batch
        Path file1 = tempDir.resolve("weather_export_001.txt");
        Files.writeString(file1, "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15");

        // When - Process first batch
        mongoSchedulerService.triggerManualProcessing();

        // Then
        assertEquals(1, weatherRecordRepository.count());
        WeatherRecord firstRecord = weatherRecordRepository.findAll().get(0);

        // Given - Second batch
        Path file2 = tempDir.resolve("weather_export_002.txt");
        Files.writeString(file2, "City: Krakow, Temperature: 12.0°C, Date: 2025-01-16");

        // When - Process second batch
        mongoSchedulerService.triggerManualProcessing();

        // Then - Both records should exist
        assertEquals(2, weatherRecordRepository.count());

        // Verify first record is still intact
        WeatherRecord stillFirstRecord = weatherRecordRepository.findById(firstRecord.getId()).orElse(null);
        assertNotNull(stillFirstRecord);
        assertEquals("Warsaw", stillFirstRecord.getCity());
        assertEquals(15.5, stillFirstRecord.getTemperature());
    }

    @Test
    void shouldHandleEmptyFileGracefully() throws IOException {
        // Given
        Path emptyFile = tempDir.resolve("weather_export_001.txt");
        Files.writeString(emptyFile, "");

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then - No records created, file not processed (empty files are skipped)
        assertEquals(0, weatherRecordRepository.count());
        assertTrue(Files.exists(emptyFile)); // Empty file remains
    }

    @Test
    void shouldCleanupOldProcessedFilesAfterProcessing() throws IOException, InterruptedException {
        // Given - Create 12 files (more than the cleanup limit of 10)
        for (int i = 1; i <= 12; i++) {
            Path file = tempDir.resolve("weather_export_" + String.format("%03d", i) + ".txt");
            Files.writeString(file, "City: City" + i + ", Temperature: 15.0°C, Date: 2025-01-15");
            Thread.sleep(10);
        }

        // When - Process all files
        for (int i = 1; i <= 12; i++) {
            mongoSchedulerService.triggerManualProcessing();
        }

        // Then - Only 10 newest processed files should remain
        Path processedDir = tempDir.resolve("processed");
        long processedFileCount = Files.list(processedDir).count();
        assertEquals(10, processedFileCount);

        // All 12 records should be in database
        assertEquals(12, weatherRecordRepository.count());
    }

    @Test
    void shouldHandleSpecialCharactersInCityNames() throws IOException {
        // Given
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                City: São Paulo, Temperature: 25.5°C, Date: 2025-01-15
                City: Москва, Temperature: -10.0°C, Date: 2025-01-15
                City: München, Temperature: 8.5°C, Date: 2025-01-15
                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(3, records.size());

        assertTrue(records.stream().anyMatch(r -> "São Paulo".equals(r.getCity())));
        assertTrue(records.stream().anyMatch(r -> "Москва".equals(r.getCity())));
        assertTrue(records.stream().anyMatch(r -> "München".equals(r.getCity())));
    }

    @Test
    void shouldPreserveTemperaturePrecision() throws IOException {
        // Given
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                City: City1, Temperature: 15.123°C, Date: 2025-01-15
                City: City2, Temperature: -25.789°C, Date: 2025-01-15
                City: City3, Temperature: 0.001°C, Date: 2025-01-15
                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        List<WeatherRecord> records = weatherRecordRepository.findAll();

        WeatherRecord city1 = weatherRecordRepository.findByCity("City1").get(0);
        assertEquals(15.123, city1.getTemperature(), 0.001);

        WeatherRecord city2 = weatherRecordRepository.findByCity("City2").get(0);
        assertEquals(-25.789, city2.getTemperature(), 0.001);

        WeatherRecord city3 = weatherRecordRepository.findByCity("City3").get(0);
        assertEquals(0.001, city3.getTemperature(), 0.001);
    }

    @Test
    void shouldHandleNoFilesAvailable() {
        // When - No files in directory
        mongoSchedulerService.triggerManualProcessing();

        // Then - No records created, no errors
        assertEquals(0, weatherRecordRepository.count());
    }

    @Test
    void shouldVerifyDocumentCountMatchesActualRecords() throws IOException {
        // Given
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15
                City: Krakow, Temperature: 12.0°C, Date: 2025-01-15
                City: Gdansk, Temperature: 10.5°C, Date: 2025-01-16
                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        long serviceCount = mongoSchedulerService.getDocumentCount();
        long repositoryCount = weatherRecordRepository.count();
        long actualRecords = weatherRecordRepository.findAll().size();

        assertEquals(3, serviceCount);
        assertEquals(3, repositoryCount);
        assertEquals(3, actualRecords);
    }

    @Test
    void shouldHandleConcurrentCityDataForDifferentDates() throws IOException {
        // Given
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15
                City: Warsaw, Temperature: 16.0°C, Date: 2025-01-16
                City: Warsaw, Temperature: 14.5°C, Date: 2025-01-17
                City: Krakow, Temperature: 12.0°C, Date: 2025-01-15
                City: Krakow, Temperature: 13.0°C, Date: 2025-01-16
                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        List<WeatherRecord> warsawRecords = weatherRecordRepository.findByCity("Warsaw");
        List<WeatherRecord> krakowRecords = weatherRecordRepository.findByCity("Krakow");

        assertEquals(3, warsawRecords.size());
        assertEquals(2, krakowRecords.size());

        // Verify all Warsaw records have different dates
        long uniqueWarsawDates = warsawRecords.stream()
                .map(WeatherRecord::getDate)
                .distinct()
                .count();
        assertEquals(3, uniqueWarsawDates);
    }

    @Test
    void shouldVerifyRecordedAtTimestampIsSet() throws IOException {
        // Given
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        Files.writeString(weatherFile, "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15");

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        WeatherRecord record = weatherRecordRepository.findAll().get(0);
        assertNotNull(record.getRecordedAt());
        assertNotNull(record.getId());
        assertEquals("Warsaw", record.getCity());
    }
}