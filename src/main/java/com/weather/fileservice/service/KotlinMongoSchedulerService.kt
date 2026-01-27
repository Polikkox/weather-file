package com.weather.fileservice.service

import com.weather.fileservice.model.KoltinWeatherRecord
import com.weather.fileservice.repository.KotlinWeatherRecordRepository
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern


@Service
class KotlinMongoSchedulerService(
    private val fileService: FileService,
    private val weatherRecordRepository: KotlinWeatherRecordRepository
) {
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    companion object {
        private val WEATHER_PATTERN = Pattern.compile("^City: ([^,]+), Temperature: ([\\d.-]+)°C, Date: (\\d{4}-\\d{2}-\\d{2})$")
        private val logger = LoggerFactory.getLogger(KotlinMongoSchedulerService::class.java)

    }

    //    @Scheduled(fixedRate = 600000) // 10 minutes = 600,000 milliseconds
    @Scheduled(fixedRate = 5000) // 5s
    fun processWeatherFiles() {
        logger.info("Starting scheduled weather file processing at ${LocalDateTime.now().format(formatter)}")

        try {


            // Step 1: Move current.txt to processing.txt (atomic)
            fileService.moveCurrentToProcessing() ?: run {
                logger.info("No current file to process or file is empty")
                return
            }

            // Step 2: Read processing.txt
            val lines = fileService.readProcessingFile()
            logger.info("Found ${lines.size} lines in file")

            // Step 3: Process each line (skip header lines)

            val processedCount = lines
                .filter { it.isNotBlank() }
                .filterNot { it.startsWith("Weather Data Export") || it.startsWith("==========") }
                .onEach { processWeatherRecord(it) }
                .count()

            logger.info("Processed $processedCount weather records")

            // Step 4: Move processing.txt to processed/batch-XXX.txt
            fileService.moveProcessingToProcessed()
            logger.info("Successfully processed ${lines.size} records and moved file to processed folder")

            // Step 5: Cleanup old processed files (keep only last 10 batches)
            fileService.cleanupOldProcessedFiles(10)
        } catch (e: IOException) {
            logger.error("Error processing weather files: ${e.message}", e)
        } catch (e: Exception) {
            logger.error("Unexpected error during weather file processing: ${e.message}", e)
        }

    }

    private fun processWeatherRecord(line: String) {

        try {
            val matcher = WEATHER_PATTERN.matcher(line.trim())

            if (!matcher.matches()) {
                logger.warn("Line does not match expected pattern: $line")
                return
            }


            val city = matcher.group(1).trim()
            val temperature = matcher.group(2).toDouble()
            val date = LocalDate.parse(matcher.group(3))
            val recordedAt = LocalDateTime.now()

            val record = KoltinWeatherRecord(city, temperature, date, recordedAt)

            val savedRecord = weatherRecordRepository.save(record)
            logger.debug("Saved weather record to MongoDB with ID: ${savedRecord.id}")
        } catch (e: Exception) {
            logger.error("Error processing weather record '${line}': ${e.message}")

        }
    }

    val documentCount: Long
        get() = weatherRecordRepository.count()

}