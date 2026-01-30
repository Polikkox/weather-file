package com.weather.fileservice.model;

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.time.LocalDate
import java.time.LocalDateTime

@Document(collection = "weather_records")
data class KoltinWeatherRecord(

    @Id
    var id: String? = null,
    var city: String,
    val temperature: Double,
    val date: LocalDate,
    val recordedAt: LocalDateTime

) {
    constructor(city: String, temperature: Double, date: LocalDate, recordedAt: LocalDateTime): this(null, city, temperature, date, recordedAt)
}