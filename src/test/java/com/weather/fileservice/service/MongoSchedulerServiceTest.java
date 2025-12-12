package com.weather.fileservice.service;

import com.weather.fileservice.model.WeatherRecord;
import com.weather.fileservice.repository.WeatherRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MongoSchedulerServiceTest {

    @Mock
    private FileService fileService;

    @Mock
    private WeatherRecordRepository weatherRecordRepository;

    @InjectMocks
    private MongoSchedulerService mongoSchedulerService;

    private Path testProcessingFile;

    @BeforeEach
    void setUp() {
        testProcessingFile = Paths.get("src/main/resources/weather-data/processing.txt");
    }

    @Test
    void processWeatherFiles_shouldProcessValidFile() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "Weather Data Export",
            "==========",
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "City: Krakow, Temperature: 12.0°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        when(weatherRecordRepository.save(any(WeatherRecord.class))).thenAnswer(i -> {
            WeatherRecord record = i.getArgument(0);
            record.setId("generated-id");
            return record;
        });

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(fileService).moveCurrentToProcessing();
        verify(fileService).readProcessingFile();
        verify(weatherRecordRepository, times(2)).save(any(WeatherRecord.class));
        verify(fileService).moveProcessingToProcessed();
        verify(fileService).cleanupOldProcessedFiles(10);
    }

    @Test
    void processWeatherFiles_shouldHandleNullProcessingFile() throws IOException {
        // Given
        when(fileService.moveCurrentToProcessing()).thenReturn(null);

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(fileService).moveCurrentToProcessing();
        verify(fileService, never()).readProcessingFile();
        verify(weatherRecordRepository, never()).save(any(WeatherRecord.class));
        verify(fileService, never()).moveProcessingToProcessed();
    }

    @Test
    void processWeatherFiles_shouldHandleEmptyFile() throws IOException {
        // Given
        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(Collections.emptyList());

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(fileService).moveCurrentToProcessing();
        verify(fileService).readProcessingFile();
        verify(weatherRecordRepository, never()).save(any(WeatherRecord.class));
        verify(fileService).moveProcessingToProcessed();
        verify(fileService).cleanupOldProcessedFiles(10);
    }

    @Test
    void processWeatherFiles_shouldHandleIOException() throws IOException {
        // Given
        when(fileService.moveCurrentToProcessing()).thenThrow(new IOException("File error"));

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(fileService).moveCurrentToProcessing();
        verify(fileService, never()).readProcessingFile();
        verify(weatherRecordRepository, never()).save(any(WeatherRecord.class));
    }

    @Test
    void processWeatherFiles_shouldSkipHeaderLines() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "Weather Data Export",
            "==========",
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "",
            "  "
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        when(weatherRecordRepository.save(any(WeatherRecord.class))).thenAnswer(i -> {
            WeatherRecord record = i.getArgument(0);
            record.setId("generated-id");
            return record;
        });

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(weatherRecordRepository, times(1)).save(any(WeatherRecord.class));
    }


    @Test
    void processWeatherFiles_shouldParseValidWeatherData() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);

        ArgumentCaptor<WeatherRecord> recordCaptor = ArgumentCaptor.forClass(WeatherRecord.class);
        when(weatherRecordRepository.save(recordCaptor.capture())).thenAnswer(i -> {
            WeatherRecord record = i.getArgument(0);
            record.setId("generated-id");
            return record;
        });

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        WeatherRecord captured = recordCaptor.getValue();
        assertEquals("Warsaw", captured.getCity());
        assertEquals(15.5, captured.getTemperature());
        assertEquals(LocalDate.of(2025, 1, 15), captured.getDate());
        assertNotNull(captured.getRecordedAt());
    }

    @Test
    void processWeatherFiles_shouldHandleNegativeTemperature() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: Moscow, Temperature: -25.3°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);

        ArgumentCaptor<WeatherRecord> recordCaptor = ArgumentCaptor.forClass(WeatherRecord.class);
        when(weatherRecordRepository.save(recordCaptor.capture())).thenAnswer(i -> {
            WeatherRecord record = i.getArgument(0);
            record.setId("generated-id");
            return record;
        });

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        WeatherRecord captured = recordCaptor.getValue();
        assertEquals("Moscow", captured.getCity());
        assertEquals(-25.3, captured.getTemperature());
    }

    @Test
    void processWeatherFiles_shouldSkipInvalidLines() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "Invalid line format",
            "City: Krakow, Temperature: 12.0°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        when(weatherRecordRepository.save(any(WeatherRecord.class))).thenAnswer(i -> {
            WeatherRecord record = i.getArgument(0);
            record.setId("generated-id");
            return record;
        });

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(weatherRecordRepository, times(2)).save(any(WeatherRecord.class));
    }

    @Test
    void processWeatherFiles_shouldHandleParsingException() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: invalid, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(weatherRecordRepository, never()).save(any(WeatherRecord.class));
    }

    @Test
    void processWeatherFiles_shouldHandleInvalidDateFormat() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-13-45"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(weatherRecordRepository, never()).save(any(WeatherRecord.class));
    }

    @Test
    void processWeatherFiles_shouldHandleRepositorySaveException() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        when(weatherRecordRepository.save(any(WeatherRecord.class)))
            .thenThrow(new RuntimeException("Database error"));

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(weatherRecordRepository).save(any(WeatherRecord.class));
        verify(fileService).moveProcessingToProcessed();
    }

    @Test
    void getDocumentCount_shouldReturnCount() {
        // Given
        when(weatherRecordRepository.count()).thenReturn(42L);

        // When
        long count = mongoSchedulerService.getDocumentCount();

        // Then
        assertEquals(42L, count);
        verify(weatherRecordRepository).count();
    }

    @Test
    void triggerManualProcessing_shouldCallProcessWeatherFiles() throws IOException {
        // Given
        when(fileService.moveCurrentToProcessing()).thenReturn(null);

        // When
        mongoSchedulerService.triggerManualProcessing();

        // Then
        verify(fileService).moveCurrentToProcessing();
    }

    @Test
    void processWeatherFiles_shouldHandleCityWithSpaces() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: New York, Temperature: 20.5°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);

        ArgumentCaptor<WeatherRecord> recordCaptor = ArgumentCaptor.forClass(WeatherRecord.class);
        when(weatherRecordRepository.save(recordCaptor.capture())).thenAnswer(i -> {
            WeatherRecord record = i.getArgument(0);
            record.setId("generated-id");
            return record;
        });

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        WeatherRecord captured = recordCaptor.getValue();
        assertEquals("New York", captured.getCity());
    }

    @Test
    void processWeatherFiles_shouldHandleNullLine() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            null,
            "City: Krakow, Temperature: 12.0°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        when(weatherRecordRepository.save(any(WeatherRecord.class))).thenAnswer(i -> {
            WeatherRecord record = i.getArgument(0);
            record.setId("generated-id");
            return record;
        });

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(weatherRecordRepository, times(2)).save(any(WeatherRecord.class));
    }

    @Test
    void processWeatherFiles_shouldContinueProcessingAfterSingleRecordFailure() throws IOException {
        // Given
        List<String> lines = Arrays.asList(
            "City: Warsaw, Temperature: 15.5°C, Date: 2025-01-15",
            "City: Invalid, Temperature: bad, Date: 2025-01-15",
            "City: Krakow, Temperature: 12.0°C, Date: 2025-01-15"
        );

        when(fileService.moveCurrentToProcessing()).thenReturn(testProcessingFile);
        when(fileService.readProcessingFile()).thenReturn(lines);
        when(weatherRecordRepository.save(any(WeatherRecord.class))).thenAnswer(i -> {
            WeatherRecord record = i.getArgument(0);
            record.setId("generated-id");
            return record;
        });

        // When
        mongoSchedulerService.processWeatherFiles();

        // Then
        verify(weatherRecordRepository, times(2)).save(any(WeatherRecord.class));
        verify(fileService).moveProcessingToProcessed();
    }

//    @Test
//    void processWeatherFiles_shouldHandleRuntimeException() throws IOException {
//        // Given
//        when(fileService.moveCurrentToProcessing()).thenThrow(new RuntimeException("Unexpected error"));
//
//        // When
//        mongoSchedulerService.processWeatherFiles();
//
//        // Then
//        verify(fileService).moveCurrentToProcessing();
//        verify(fileService, never()).readProcessingFile();
//    }
}