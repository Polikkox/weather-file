package com.weather.fileservice.controller;

import com.weather.fileservice.api.DefaultApiDelegate
import com.weather.fileservice.service.KotlinMongoSchedulerService
import org.springframework.context.annotation.Primary
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Controller

@Controller
@Primary
class KotlinFileServiceController(
    private val mongoSchedulerService: KotlinMongoSchedulerService
) : DefaultApiDelegate {

    override fun checkDocumentsCount(): ResponseEntity<Int?> {
        val count = mongoSchedulerService.documentCount
        return ResponseEntity.ok<Int>(count.toInt())
    }
}

