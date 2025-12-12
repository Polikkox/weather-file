package com.weather.fileservice.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Document(collection = "weather_records")
public class WeatherRecord {

    @Id
    private String id;

    private String city;
    private Double temperature;
    private LocalDate date;
    private LocalDateTime recordedAt;

    public WeatherRecord() {}

    public WeatherRecord(String city, Double temperature, LocalDate date, LocalDateTime recordedAt) {
        this.city = city;
        this.temperature = temperature;
        this.date = date;
        this.recordedAt = recordedAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public Double getTemperature() {
        return temperature;
    }

    public void setTemperature(Double temperature) {
        this.temperature = temperature;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(LocalDateTime recordedAt) {
        this.recordedAt = recordedAt;
    }

    @Override
    public String toString() {
        return "WeatherRecord{" +
                "id='" + id + '\'' +
                ", city='" + city + '\'' +
                ", temperature=" + temperature +
                ", date=" + date +
                ", recordedAt=" + recordedAt +
                '}';
    }
}