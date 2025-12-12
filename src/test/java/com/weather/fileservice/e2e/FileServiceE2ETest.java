package com.weather.fileservice.e2e;

import com.weather.fileservice.model.WeatherRecord;
import com.weather.fileservice.repository.WeatherRecordRepository;
import com.weather.fileservice.service.FileService;
import com.weather.fileservice.service.MongoSchedulerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.greaterThan;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
class FileServiceE2ETest {

    @Container
    static MongoDBContainer mongoDBContainer = new MongoDBContainer(DockerImageName.parse("mongo:7.0"))
            .withExposedPorts(27017);

    @DynamicPropertySource
    static void setProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", mongoDBContainer::getReplicaSetUrl);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WeatherRecordRepository weatherRecordRepository;

    @Autowired
    private MongoSchedulerService mongoSchedulerService;

    @Autowired
    private FileService fileService;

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
    void shouldProcessWeatherFileAndSaveToMongoDB() throws IOException {
        // Given - Create a weather export file
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                Weather Data Export
                ==========
                City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15
                City: Krakow, Temperature: 12.0°C, Date: 2025-01-15
                City: Gdansk, Temperature: 10.5°C, Date: 2025-01-16
                """;
        Files.writeString(weatherFile, content);

        // When - Trigger manual processing
        mongoSchedulerService.triggerManualProcessing();

        // Then - Verify records are saved in MongoDB
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(3, records.size());

        // Verify first record
        WeatherRecord warsawRecord = records.stream()
                .filter(r -> "Warsaw".equals(r.getCity()))
                .findFirst()
                .orElseThrow();
        assertEquals(15.5, warsawRecord.getTemperature());
        assertEquals(LocalDate.of(2025, 1, 15), warsawRecord.getDate());
        assertNotNull(warsawRecord.getId());
        assertNotNull(warsawRecord.getRecordedAt());

        // Verify file was moved to processed
        assertFalse(Files.exists(weatherFile));
        Path processingFile = tempDir.resolve("processing.txt");
        assertFalse(Files.exists(processingFile));

        Path processedDir = tempDir.resolve("processed");
        assertTrue(Files.exists(processedDir));
        List<Path> processedFiles = Files.list(processedDir).toList();
        assertEquals(1, processedFiles.size());
    }

    @Test
    void shouldHandleMultipleWeatherFilesInOrder() throws IOException, InterruptedException {
        // Given - Create multiple weather export files
        Path weatherFile1 = tempDir.resolve("weather_export_001.txt");
        Files.writeString(weatherFile1, "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15\n");
        Thread.sleep(100); // Ensure different timestamps

        Path weatherFile2 = tempDir.resolve("weather_export_002.txt");
        Files.writeString(weatherFile2, "City: Krakow, Temperature: 12.0°C, Date: 2025-01-16\n");

        // When - Process first file
        mongoSchedulerService.triggerManualProcessing();

        // Then - Verify only first file was processed
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(1, records.size());
        assertEquals("Warsaw", records.get(0).getCity());
        assertFalse(Files.exists(weatherFile1));
        assertTrue(Files.exists(weatherFile2));

        // When - Process second file
        mongoSchedulerService.triggerManualProcessing();

        // Then - Verify second file was processed
        records = weatherRecordRepository.findAll();
        assertEquals(2, records.size());
        assertFalse(Files.exists(weatherFile2));
    }

    @Test
    void shouldSkipInvalidLinesAndProcessValidOnes() throws IOException {
        // Given - Create file with mix of valid and invalid lines
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                Weather Data Export
                City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15
                Invalid line without pattern
                City: Krakow, Temperature: invalid-temp, Date: 2025-01-15
                City: Gdansk, Temperature: 10.5°C, Date: 2025-01-16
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
    }

    @Test
    void shouldHandleEmptyWeatherFile() throws IOException {
        // Given - Create empty weather file
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        Files.writeString(weatherFile, "");

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then - No records should be created, but file should not be processed
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(0, records.size());
        assertTrue(Files.exists(weatherFile)); // Empty files are skipped
    }

    @Test
    void shouldCleanupOldProcessedFiles() throws IOException, InterruptedException {
        // Given - Create 12 weather files
        for (int i = 1; i <= 12; i++) {
            Path weatherFile = tempDir.resolve("weather_export_" + String.format("%03d", i) + ".txt");
            Files.writeString(weatherFile, "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15\n");
            Thread.sleep(10); // Ensure different timestamps
        }

        // When - Process all files
        for (int i = 1; i <= 12; i++) {
            mongoSchedulerService.triggerManualProcessing();
        }

        // Then - Only 10 processed files should remain
        Path processedDir = tempDir.resolve("processed");
        List<Path> processedFiles = Files.list(processedDir).toList();
        assertEquals(10, processedFiles.size());
    }

    @Test
    void shouldHandleFileWithHeadersAndEmptyLines() throws IOException {
        // Given - Create file with headers and empty lines
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                Weather Data Export
                ==========

                City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15

                ==========
                City: Krakow, Temperature: 12.0°C, Date: 2025-01-15

                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then - Only data lines should be processed
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(2, records.size());
    }

    @Test
    void shouldHandleNegativeTemperatures() throws IOException {
        // Given - Create file with negative temperatures
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                City: Moscow, Temperature: -25.5°C, Date: 2025-01-15
                City: Helsinki, Temperature: -15.0°C, Date: 2025-01-15
                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(2, records.size());

        WeatherRecord moscowRecord = records.stream()
                .filter(r -> "Moscow".equals(r.getCity()))
                .findFirst()
                .orElseThrow();
        assertEquals(-25.5, moscowRecord.getTemperature());
    }

    @Test
    void shouldFindRecordsByCity() throws IOException {
        // Given - Create file with multiple cities
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15
                City: Krakow, Temperature: 12.0°C, Date: 2025-01-15
                City: Warsaw, Temperature: 16.5°C, Date: 2025-01-16
                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then - Query by city
        List<WeatherRecord> warsawRecords = weatherRecordRepository.findByCity("Warsaw");
        assertEquals(2, warsawRecords.size());
        assertTrue(warsawRecords.stream().allMatch(r -> "Warsaw".equals(r.getCity())));

        List<WeatherRecord> krakowRecords = weatherRecordRepository.findByCity("Krakow");
        assertEquals(1, krakowRecords.size());
    }

    @Test
    void shouldReturnCorrectDocumentCount() throws IOException {
        // Given - Create file with weather data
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
        long count = mongoSchedulerService.getDocumentCount();
        assertEquals(3, count);
    }

    @Test
    void shouldHandleCitiesWithSpaces() throws IOException {
        // Given - Create file with cities containing spaces
        Path weatherFile = tempDir.resolve("weather_export_001.txt");
        String content = """
                City: New York, Temperature: 20.5°C, Date: 2025-01-15
                City: Los Angeles, Temperature: 25.0°C, Date: 2025-01-15
                City: San Francisco, Temperature: 18.5°C, Date: 2025-01-15
                """;
        Files.writeString(weatherFile, content);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(3, records.size());

        WeatherRecord newYorkRecord = records.stream()
                .filter(r -> "New York".equals(r.getCity()))
                .findFirst()
                .orElseThrow();
        assertEquals("New York", newYorkRecord.getCity());
        assertEquals(20.5, newYorkRecord.getTemperature());
    }

    @Test
    void shouldNotProcessWhenNoFilesAvailable() {
        // Given - No weather files in directory

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(0, records.size());
    }

    @Test
    void shouldPersistRecordsAcrossMultipleProcessingCycles() throws IOException {
        // Given - First batch
        Path weatherFile1 = tempDir.resolve("weather_export_001.txt");
        Files.writeString(weatherFile1, "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15\n");

        mongoSchedulerService.triggerManualProcessing();

        // When - Second batch
        Path weatherFile2 = tempDir.resolve("weather_export_002.txt");
        Files.writeString(weatherFile2, "City: Krakow, Temperature: 12.0°C, Date: 2025-01-16\n");

        mongoSchedulerService.triggerManualProcessing();

        // Then - All records should be persisted
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(2, records.size());
    }
}