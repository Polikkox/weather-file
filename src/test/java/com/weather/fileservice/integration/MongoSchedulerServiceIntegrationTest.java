package com.weather.fileservice.integration;

import com.weather.fileservice.model.WeatherRecord;
import com.weather.fileservice.repository.WeatherRecordRepository;
import com.weather.fileservice.service.FileService;
import com.weather.fileservice.service.MongoSchedulerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Integration tests for MongoSchedulerService with real MongoDB (Testcontainers)
 * and mocked FileService.
 *
 * These tests verify the integration between MongoSchedulerService and MongoDB,
 * focusing on data persistence and retrieval without involving the file system.
 */
@SpringBootTest
@Testcontainers
class MongoSchedulerServiceIntegrationTest {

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
    private WeatherRecordRepository weatherRecordRepository;

    @MockBean
    private FileService fileService;

    @BeforeEach
    void setUp() {
        weatherRecordRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        weatherRecordRepository.deleteAll();
    }

    @Test
    void shouldProcessWeatherDataAndPersistToMongoDB() throws IOException {
        // Given
        Path processingFile = Paths.get("processing.txt");
        List<String> lines = Arrays.asList(
            "Weather Data Export",
            "==========",
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "City: Krakow, Temperature: 12.0°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(2, records.size());

        WeatherRecord warsawRecord = records.stream()
                .filter(r -> "Warsaw".equals(r.getCity()))
                .findFirst()
                .orElseThrow();

        assertEquals("Warsaw", warsawRecord.getCity());
        assertEquals(15.5, warsawRecord.getTemperature());
        assertEquals(LocalDate.of(2025, 1, 15), warsawRecord.getDate());
        assertNotNull(warsawRecord.getId());
        assertNotNull(warsawRecord.getRecordedAt());

        verify(fileService).moveCurrentToProcessing();
        verify(fileService).readProcessingFile();
        verify(fileService).moveProcessingToProcessed();
        verify(fileService).cleanupOldProcessedFiles(10);
    }

    @Test
    void shouldPersistMultipleRecordsForSameCity() throws IOException {
        // Given
        Path processingFile = Paths.get("processing.txt");
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "City: Warsaw, Temperature: 16.0°C, Date: 2025-01-16",
            "City: Warsaw, Temperature: 14.5°C, Date: 2025-01-17"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        List<WeatherRecord> allRecords = weatherRecordRepository.findAll();
        assertEquals(3, allRecords.size());

        List<WeatherRecord> warsawRecords = weatherRecordRepository.findByCity("Warsaw");
        assertEquals(3, warsawRecords.size());

        assertTrue(warsawRecords.stream().allMatch(r -> "Warsaw".equals(r.getCity())));
        assertTrue(warsawRecords.stream().allMatch(r -> r.getTemperature() >= 14.5 && r.getTemperature() <= 16.0));
    }

    @Test
    void shouldQueryRecordsByCity() throws IOException {
        // Given
        Path processingFile = Paths.get("processing.txt");
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "City: Krakow, Temperature: 12.0°C, Date: 2025-01-15",
            "City: Warsaw, Temperature: 16.0°C, Date: 2025-01-16"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        List<WeatherRecord> warsawRecords = weatherRecordRepository.findByCity("Warsaw");
        List<WeatherRecord> krakowRecords = weatherRecordRepository.findByCity("Krakow");
        List<WeatherRecord> gdanskRecords = weatherRecordRepository.findByCity("Gdansk");

        assertEquals(2, warsawRecords.size());
        assertEquals(1, krakowRecords.size());
        assertEquals(0, gdanskRecords.size());
    }

    @Test
    void shouldReturnCorrectDocumentCount() throws IOException {
        // Given
        Path processingFile = Paths.get("processing.txt");
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "City: Krakow, Temperature: 12.0°C, Date: 2025-01-15",
            "City: Gdansk, Temperature: 10.5°C, Date: 2025-01-16"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When
        mongoSchedulerService.processWeatherFiles();
        long count = mongoSchedulerService.getDocumentCount();

        // Then
        assertEquals(3, count);
        assertEquals(3, weatherRecordRepository.count());
    }

    @Test
    void shouldHandleEmptyFileGracefully() throws IOException {
        // Given
        Path processingFile = Paths.get("processing.txt");
        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(Collections.emptyList());
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        assertEquals(0, weatherRecordRepository.count());
        verify(fileService).moveProcessingToProcessed();
    }

    @Test
    void shouldSkipInvalidLinesWithoutAffectingValidRecords() throws IOException {
        // Given
        Path processingFile = Paths.get("processing.txt");
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "Invalid line format",
            "City: Krakow, Temperature: invalid, Date: 2025-01-15",
            "City: Gdansk, Temperature: 10.5°C, Date: 2025-01-16"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(2, records.size());
        assertTrue(records.stream().anyMatch(r -> "Warsaw".equals(r.getCity())));
        assertTrue(records.stream().anyMatch(r -> "Gdansk".equals(r.getCity())));
        assertFalse(records.stream().anyMatch(r -> "Krakow".equals(r.getCity())));
    }

    @Test
    void shouldPersistNegativeTemperatures() throws IOException {
        // Given
        Path processingFile = Paths.get("processing.txt");
        List<String> lines = Arrays.asList(
            "City: Moscow, Temperature: -25.5°C, Date: 2025-01-15",
            "City: Helsinki, Temperature: -15.0°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When
        mongoSchedulerService.processWeatherFiles();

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
    void shouldPersistRecordsAcrossMultipleProcessingCycles() throws IOException {
        // Given - First cycle
        Path processingFile = Paths.get("processing.txt");
        List<String> firstBatch = Collections.singletonList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(firstBatch);
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When - First cycle
        mongoSchedulerService.processWeatherFiles();

        // Then
        assertEquals(1, weatherRecordRepository.count());

        // Given - Second cycle
        List<String> secondBatch = Collections.singletonList(
            "City: Krakow, Temperature: 12.0°C, Date: 2025-01-16"
        );
        when(fileService.readProcessingFile()).thenReturn(secondBatch);

        // When - Second cycle
        mongoSchedulerService.processWeatherFiles();

        // Then
        assertEquals(2, weatherRecordRepository.count());
        assertNotNull(weatherRecordRepository.findByCity("Warsaw"));
        assertNotNull(weatherRecordRepository.findByCity("Krakow"));
    }

    @Test
    void shouldHandleFileServiceIOException() throws IOException {
        // Given
        when(fileService.moveCurrentToProcessing()).thenThrow(new IOException("File read error"));

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then - No records should be saved
        assertEquals(0, weatherRecordRepository.count());
        verify(fileService, never()).readProcessingFile();
        verify(fileService, never()).moveProcessingToProcessed();
    }

    @Test
    void shouldHandleNullFileFromFileService() throws IOException {
        // Given
        when(fileService.moveCurrentToProcessing()).thenReturn(null);

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        assertEquals(0, weatherRecordRepository.count());
        verify(fileService, never()).readProcessingFile();
    }

    @Test
    void shouldPersistRecordsWithDifferentDates() throws IOException {
        // Given
        Path processingFile = Paths.get("processing.txt");
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "City: Warsaw, Temperature: 16.0°C, Date: 2025-02-15",
            "City: Warsaw, Temperature: 17.0°C, Date: 2025-03-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(processingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        doNothing().when(fileService).moveProcessingToProcessed();
        doNothing().when(fileService).cleanupOldProcessedFiles(anyInt());

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        List<WeatherRecord> records = weatherRecordRepository.findAll();
        assertEquals(3, records.size());

        List<LocalDate> dates = records.stream()
                .map(WeatherRecord::getDate)
                .distinct()
                .toList();
        assertEquals(3, dates.size());
    }

    @Test
    void shouldVerifyMongoDBConnectionAndOperations() {
        // When - Direct repository operations
        WeatherRecord record = new WeatherRecord("TestCity", 20.0, LocalDate.now(), null);
        WeatherRecord saved = weatherRecordRepository.save(record);

        // Then - Verify MongoDB is working
        assertNotNull(saved.getId());

        WeatherRecord found = weatherRecordRepository.findById(saved.getId()).orElse(null);
        assertNotNull(found);
        assertEquals("TestCity", found.getCity());
        assertEquals(20.0, found.getTemperature());

        // Clean up
        weatherRecordRepository.delete(saved);
        assertEquals(0, weatherRecordRepository.count());
    }
}