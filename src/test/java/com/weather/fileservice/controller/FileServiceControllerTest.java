package com.weather.fileservice.controller;

import com.weather.fileservice.service.MongoSchedulerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileServiceControllerTest {

    @Mock
    private MongoSchedulerService mongoSchedulerService;

    @InjectMocks
    private FileServiceController fileServiceController;

    @Test
    void checkDocumentsCount_shouldReturnDocumentCount() {
        // Given
        long expectedCount = 42L;
        when(mongoSchedulerService.getDocumentCount()).thenReturn(expectedCount);

        // When
        ResponseEntity<Integer> response = fileServiceController.checkDocumentsCount();

        // Then
        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(42, response.getBody());
        verify(mongoSchedulerService).getDocumentCount();
    }

    @Test
    void checkDocumentsCount_shouldReturnZeroWhenNoDocuments() {
        // Given
        when(mongoSchedulerService.getDocumentCount()).thenReturn(0L);

        // When
        ResponseEntity<Integer> response = fileServiceController.checkDocumentsCount();

        // Then
        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(0, response.getBody());
        verify(mongoSchedulerService).getDocumentCount();
    }

    @Test
    void checkDocumentsCount_shouldHandleLargeCount() {
        // Given
        long largeCount = 1000000L;
        when(mongoSchedulerService.getDocumentCount()).thenReturn(largeCount);

        // When
        ResponseEntity<Integer> response = fileServiceController.checkDocumentsCount();

        // Then
        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(1000000, response.getBody());
        verify(mongoSchedulerService).getDocumentCount();
    }
}