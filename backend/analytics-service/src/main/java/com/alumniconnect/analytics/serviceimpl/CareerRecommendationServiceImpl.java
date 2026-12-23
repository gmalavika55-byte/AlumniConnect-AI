package com.alumniconnect.analytics.serviceimpl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.alumniconnect.analytics.entity.CareerRecommendation;
import com.alumniconnect.analytics.exception.ResourceNotFoundException;
import com.alumniconnect.analytics.repository.CareerRecommendationRepository;
import com.alumniconnect.analytics.service.CareerRecommendationService;

@Service
public class CareerRecommendationServiceImpl implements CareerRecommendationService {

    @Autowired
    private CareerRecommendationRepository careerRecommendationRepository;

    @Autowired
    private RestTemplate restTemplate;

    @Value("${auth-service.url:http://localhost:8101}")
    private String authServiceUrl;

    private String authUrl(String path) {
        String base = authServiceUrl == null ? "" : authServiceUrl.trim().replaceAll("/+$", "");
        return base + path;
    }

    @Override
    public CareerRecommendation addRecommendation(CareerRecommendation recommendation) {
        CareerRecommendation saved = careerRecommendationRepository.save(recommendation);
        hydrateStudentProfile(saved);
        return saved;
    }

    @Override
    public CareerRecommendation updateRecommendation(CareerRecommendation recommendation) {
        CareerRecommendation saved = careerRecommendationRepository.save(recommendation);
        hydrateStudentProfile(saved);
        return saved;
    }

    @Override
    public void deleteRecommendation(Integer careerId) {
        CareerRecommendation recommendation = careerRecommendationRepository.findById(careerId)
                .orElseThrow(() -> new ResourceNotFoundException("Career Recommendation not found"));
        careerRecommendationRepository.delete(recommendation);
    }

    @Override
    public CareerRecommendation getRecommendationById(Integer careerId) {
        CareerRecommendation recommendation = careerRecommendationRepository.findById(careerId)
                .orElseThrow(() -> new ResourceNotFoundException("Career Recommendation not found"));
        hydrateStudentProfile(recommendation);
        return recommendation;
    }

    @Override
    public List<CareerRecommendation> getAllRecommendations() {
        List<CareerRecommendation> list = careerRecommendationRepository.findAll();
        if (list.isEmpty()) {
            return list;
        }
        java.util.Map<Integer, Object> studentMap = new java.util.HashMap<>();
        try {
            Object[] students = restTemplate.getForObject(authUrl("/student/getall"), Object[].class);
            if (students != null) {
                for (Object obj : students) {
                    if (obj instanceof java.util.Map<?, ?> m && m.get("studentId") instanceof Number num) {
                        studentMap.put(num.intValue(), obj);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("[CareerRecommendationService] Failed batch student fetch: " + e.getMessage());
        }
        for (CareerRecommendation rec : list) {
            if (rec.getStudentId() != null && studentMap.containsKey(rec.getStudentId())) {
                rec.setStudent(studentMap.get(rec.getStudentId()));
            } else {
                hydrateStudentProfile(rec);
            }
        }
        return list;
    }

    private void hydrateStudentProfile(CareerRecommendation recommendation) {
        if (recommendation.getStudentId() != null) {
            try {
                Object student = restTemplate.getForObject(
                        authUrl("/student/get/" + recommendation.getStudentId()), Object.class);
                recommendation.setStudent(student);
            } catch (Exception e) {
                recommendation.setStudent(null);
            }
        }
    }
}
