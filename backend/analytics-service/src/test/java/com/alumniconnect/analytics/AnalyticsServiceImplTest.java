package com.alumniconnect.analytics;

import com.alumniconnect.analytics.entity.CareerOutcome;
import com.alumniconnect.analytics.repository.CareerOutcomeRepository;
import com.alumniconnect.analytics.serviceimpl.AnalyticsServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnalyticsServiceImplTest {

    private CareerOutcomeRepository careerOutcomeRepository;
    private RestTemplate restTemplate;
    private AnalyticsServiceImpl service;

    @BeforeEach
    void setUp() {
        careerOutcomeRepository = mock(CareerOutcomeRepository.class);
        restTemplate = mock(RestTemplate.class);
        service = new AnalyticsServiceImpl();
        ReflectionTestUtils.setField(service, "careerOutcomeRepository", careerOutcomeRepository);
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(service, "authServiceUrl", "http://auth-service:8101");
        ReflectionTestUtils.setField(service, "eventServiceUrl", "http://event-service:8103");

        when(restTemplate.getForObject("http://auth-service:8101/student/getall", List.class))
                .thenReturn(List.of(Map.of("studentId", 1), Map.of("studentId", 2)));
        when(restTemplate.getForObject("http://auth-service:8101/alumni/getall", List.class))
                .thenReturn(List.of(Map.of("alumniId", 10), Map.of("alumniId", 11), Map.of("alumniId", 12)));
        when(restTemplate.getForObject("http://event-service:8103/event/getall", List.class))
                .thenReturn(List.of(
                        Map.of("category", "Career", "title", "Campus Placement Drive"),
                        Map.of("category", "Workshop", "title", "Spring Boot Session")
                ));
    }

    @Test
    void getPlacementAnalyticsComputesActualMetricsFromCanonicalOutcomes() {
        when(careerOutcomeRepository.findAll()).thenReturn(canonicalOutcomes());

        Map<String, Object> result = service.getPlacementAnalytics();

        assertEquals(80.0, result.get("overallPlacementRate"));
        assertEquals(8.12, result.get("averageSalaryPackage"));
        assertEquals(18.0, result.get("highestSalaryPackage"));
        assertEquals(2, result.get("totalStudentsCount"));
        assertEquals(3, result.get("totalAlumniPlaced"));
        assertEquals(1, result.get("placementDrivesCount"));
        assertTrue(result.get("placementDrives") instanceof List<?>);
        verify(careerOutcomeRepository, times(1)).findAll();
    }

    @Test
    void getPlacementAnalyticsUsesOnlyPlacedRecordsForSalaryMetrics() {
        List<CareerOutcome> mixed = Arrays.asList(
                outcome("PLACED", 10.0),
                outcome("placed", 14.0),
                outcome("NOT_PLACED", 99.0),
                outcome("NOT_PLACED", 0.0)
        );
        when(careerOutcomeRepository.findAll()).thenReturn(mixed);

        Map<String, Object> result = service.getPlacementAnalytics();

        assertEquals(50.0, result.get("overallPlacementRate"));
        assertEquals(12.0, result.get("averageSalaryPackage"));
        assertEquals(14.0, result.get("highestSalaryPackage"));
    }

    @Test
    void getPlacementAnalyticsHandlesEmptyAndNullOutcomesSafely() {
        when(careerOutcomeRepository.findAll()).thenReturn(Collections.emptyList());

        Map<String, Object> emptyResult = service.getPlacementAnalytics();

        assertEquals(0.0, emptyResult.get("overallPlacementRate"));
        assertEquals(0.0, emptyResult.get("averageSalaryPackage"));
        assertEquals(0.0, emptyResult.get("highestSalaryPackage"));
        assertEquals(2, emptyResult.get("totalStudentsCount"));
        assertEquals(3, emptyResult.get("totalAlumniPlaced"));
        assertEquals(1, emptyResult.get("placementDrivesCount"));

        when(careerOutcomeRepository.findAll()).thenReturn(null);

        Map<String, Object> nullResult = service.getPlacementAnalytics();

        assertEquals(0.0, nullResult.get("overallPlacementRate"));
        assertEquals(0.0, nullResult.get("averageSalaryPackage"));
        assertEquals(0.0, nullResult.get("highestSalaryPackage"));
    }

    @Test
    void getPlacementAnalyticsHandlesAllNotPlacedAndNullSalarySafely() {
        when(careerOutcomeRepository.findAll()).thenReturn(Arrays.asList(
                outcome("NOT_PLACED", 0.0),
                outcome("NOT_PLACED", null)
        ));

        Map<String, Object> result = service.getPlacementAnalytics();

        assertEquals(0.0, result.get("overallPlacementRate"));
        assertEquals(0.0, result.get("averageSalaryPackage"));
        assertEquals(0.0, result.get("highestSalaryPackage"));
    }

    private CareerOutcome outcome(String status, Double packageLpa) {
        return new CareerOutcome(null, null, 2024, "CSE", 8.0, "Java", "SDE", status, "Acme", "Engineer", packageLpa, 2024);
    }

    private List<CareerOutcome> canonicalOutcomes() {
        return Arrays.asList(
                outcome("PLACED", 7.2),
                outcome("PLACED", 12.5),
                outcome("PLACED", 6.5),
                outcome("NOT_PLACED", 0.0),
                outcome("PLACED", 8.4),
                outcome("PLACED", 9.5),
                outcome("PLACED", 6.8),
                outcome("PLACED", 5.5),
                outcome("NOT_PLACED", 0.0),
                outcome("PLACED", 18.0),
                outcome("PLACED", 7.8),
                outcome("PLACED", 14.2),
                outcome("PLACED", 9.0),
                outcome("NOT_PLACED", 0.0),
                outcome("PLACED", 4.5),
                outcome("PLACED", 6.5),
                outcome("PLACED", 6.0),
                outcome("NOT_PLACED", 0.0),
                outcome("PLACED", 8.0),
                outcome("PLACED", 6.8),
                outcome("PLACED", 6.2),
                outcome("NOT_PLACED", 0.0),
                outcome("PLACED", 7.5),
                outcome("PLACED", 5.8),
                outcome("PLACED", 4.8),
                outcome("NOT_PLACED", 0.0),
                outcome("PLACED", 7.0),
                outcome("PLACED", 11.8),
                outcome("PLACED", 6.5),
                outcome("NOT_PLACED", 0.0),
                outcome("PLACED", 10.5),
                outcome("PLACED", 6.2),
                outcome("PLACED", 6.5),
                outcome("PLACED", 5.2),
                outcome("PLACED", 10.8),
                outcome("PLACED", 8.5),
                outcome("PLACED", 12.0),
                outcome("NOT_PLACED", 0.0),
                outcome("PLACED", 7.2),
                outcome("PLACED", 6.0)
        );
    }
}
