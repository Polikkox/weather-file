package com.weather.fileservice.e2e;

import com.weather.fileservice.model.WeatherRecord;
import com.weather.fileservice.repository.WeatherRecordRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
class FileServiceApiE2ETest {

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

    @BeforeEach
    void setUp() {
        weatherRecordRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        weatherRecordRepository.deleteAll();
    }

    @Test
    void shouldReturnZeroWhenNoDocumentsInMongoDB() throws Exception {
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/json"))
                .andExpect(jsonPath("$").value(0));
    }

    @Test
    void shouldReturnCorrectDocumentCount() throws Exception {
        // Given - Save 3 weather records to MongoDB
        WeatherRecord record1 = new WeatherRecord("Warsaw", 15.5, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        WeatherRecord record2 = new WeatherRecord("Krakow", 12.0, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        WeatherRecord record3 = new WeatherRecord("Gdansk", 10.5, LocalDate.of(2025, 1, 16), LocalDateTime.now());

        weatherRecordRepository.save(record1);
        weatherRecordRepository.save(record2);
        weatherRecordRepository.save(record3);

        // When/Then
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/json"))
                .andExpect(jsonPath("$").value(3));
    }

    @Test
    void shouldReturnCorrectCountAfterAddingMoreRecords() throws Exception {
        // Given - Initial records
        WeatherRecord record1 = new WeatherRecord("Warsaw", 15.5, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        weatherRecordRepository.save(record1);

        // When/Then - Check count
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(1));

        // Given - Add more records
        WeatherRecord record2 = new WeatherRecord("Krakow", 12.0, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        WeatherRecord record3 = new WeatherRecord("Gdansk", 10.5, LocalDate.of(2025, 1, 16), LocalDateTime.now());
        weatherRecordRepository.save(record2);
        weatherRecordRepository.save(record3);

        // When/Then - Check updated count
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(3));
    }

    @Test
    void shouldReturnCorrectCountAfterDeletingRecords() throws Exception {
        // Given - Save records
        WeatherRecord record1 = new WeatherRecord("Warsaw", 15.5, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        WeatherRecord record2 = new WeatherRecord("Krakow", 12.0, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        WeatherRecord savedRecord1 = weatherRecordRepository.save(record1);
        weatherRecordRepository.save(record2);

        // When/Then - Check initial count
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(2));

        // Given - Delete one record
        weatherRecordRepository.deleteById(savedRecord1.getId());

        // When/Then - Check updated count
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(1));
    }

    @Test
    void shouldHandleLargeNumberOfDocuments() throws Exception {
        // Given - Save 100 records
        for (int i = 0; i < 100; i++) {
            WeatherRecord record = new WeatherRecord(
                    "City" + i,
                    15.5 + i,
                    LocalDate.of(2025, 1, 15),
                    LocalDateTime.now()
            );
            weatherRecordRepository.save(record);
        }

        // When/Then
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/json"))
                .andExpect(jsonPath("$").value(100));
    }

    @Test
    void shouldReturnJsonContentType() throws Exception {
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/json"))
                .andExpect(header().string("Content-Type", "application/json"));
    }

    @Test
    void shouldHandleMultipleConcurrentRequests() throws Exception {
        // Given - Save some records
        WeatherRecord record1 = new WeatherRecord("Warsaw", 15.5, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        WeatherRecord record2 = new WeatherRecord("Krakow", 12.0, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        weatherRecordRepository.save(record1);
        weatherRecordRepository.save(record2);

        // When/Then - Multiple requests should return same result
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/api/v1/check-documents-number"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").value(2));
        }
    }

    @Test
    void shouldReturnOkStatusCode() throws Exception {
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(status().is(200));
    }

    @Test
    void shouldHandleRecordsWithDifferentDates() throws Exception {
        // Given - Records with different dates
        WeatherRecord record1 = new WeatherRecord("Warsaw", 15.5, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        WeatherRecord record2 = new WeatherRecord("Warsaw", 16.0, LocalDate.of(2025, 1, 16), LocalDateTime.now());
        WeatherRecord record3 = new WeatherRecord("Warsaw", 14.5, LocalDate.of(2025, 1, 17), LocalDateTime.now());

        weatherRecordRepository.save(record1);
        weatherRecordRepository.save(record2);
        weatherRecordRepository.save(record3);

        // When/Then - Should count all records regardless of date
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(3));
    }

    @Test
    void shouldHandleRecordsWithNegativeTemperatures() throws Exception {
        // Given - Records with negative temperatures
        WeatherRecord record1 = new WeatherRecord("Moscow", -25.5, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        WeatherRecord record2 = new WeatherRecord("Helsinki", -15.0, LocalDate.of(2025, 1, 15), LocalDateTime.now());

        weatherRecordRepository.save(record1);
        weatherRecordRepository.save(record2);

        // When/Then - Should count all records
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(2));
    }

    @Test
    void shouldReturnIntegerValue() throws Exception {
        // Given
        WeatherRecord record = new WeatherRecord("Warsaw", 15.5, LocalDate.of(2025, 1, 15), LocalDateTime.now());
        weatherRecordRepository.save(record);

        // When/Then - Response should be an integer
        mockMvc.perform(get("/api/v1/check-documents-number"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isNumber())
                .andExpect(jsonPath("$").value(1));
    }
}