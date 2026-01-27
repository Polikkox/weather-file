package com.weather.fileservice.repository;

import com.weather.fileservice.model.KoltinWeatherRecord
import org.springframework.data.mongodb.repository.MongoRepository
import org.springframework.stereotype.Repository
import java.util.List

@Repository
interface KotlinWeatherRecordRepository : MongoRepository<KoltinWeatherRecord, String> {

    fun findByCity(city: String): List<KoltinWeatherRecord>
}