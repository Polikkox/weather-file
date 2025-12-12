package com.weather.fileservice.repository;

import com.weather.fileservice.model.WeatherRecord;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface WeatherRecordRepository extends MongoRepository<WeatherRecord, String> {

    List<WeatherRecord> findByCity(String city);
}