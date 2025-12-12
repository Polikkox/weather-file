package com.weather.fileservice.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;

import com.weather.fileservice.api.DefaultApiDelegate;
import com.weather.fileservice.service.MongoSchedulerService;

@Controller
public class FileServiceController implements DefaultApiDelegate {

    @Autowired
    private MongoSchedulerService mongoSchedulerService;

    @Override
    public ResponseEntity<Integer> checkDocumentsCount() {
        long count = mongoSchedulerService.getDocumentCount();
        return ResponseEntity.ok((int) count);
    }
}
