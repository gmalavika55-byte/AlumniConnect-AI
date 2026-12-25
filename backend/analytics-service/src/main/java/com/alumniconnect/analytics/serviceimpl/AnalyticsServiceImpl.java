package com.alumniconnect.analytics.serviceimpl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import com.alumniconnect.analytics.entity.CareerOutcome;
import com.alumniconnect.analytics.repository.CareerOutcomeRepository;
import com.alumniconnect.analytics.service.AnalyticsService;

@Service
public class AnalyticsServiceImpl implements AnalyticsService {

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private CareerOutcomeRepository careerOutcomeRepository;

    @Value("${auth-service.url:http://localhost:8101}")
    private String authServiceUrl;

    @Value("${event-service.url:http://localhost:8103}")
    private String eventServiceUrl;

    private String normalizeBaseUrl(String baseUrl) {
        return baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
    }

    private List<?> fetchListWithRetry(String url, String label) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                List<?> response = restTemplate.getForObject(url, List.class);
                return response != null ? response : Collections.emptyList();
            } catch (HttpServerErrorException | ResourceAccessException e) {
                if (attempt < 2) {
                    System.err.println("[AnalyticsService] Transient failure calling " + label + " (" + e.getMessage() + "), retrying...");
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    continue;
                }
                System.err.println("[AnalyticsService] Failed calling " + label + ": " + e.getMessage());
            } catch (Exception e) {
                System.err.println("[AnalyticsService] Error calling " + label + ": " + e.getMessage());
                break;
            }
        }
        return null;
    }

    @Override
    public Map<String, Object> getCareerAnalytics() {
        Map<String, Object> result = new HashMap<>();
        String authBase = normalizeBaseUrl(authServiceUrl);

        List<?> alumniList = fetchListWithRetry(authBase + "/alumni/getall", "auth-service /alumni/getall");
        if (alumniList == null) {
            result.put("totalAlumniProfiles", 0);
            result.put("employerOrganizations", Collections.emptyMap());
            result.put("roleDistribution", Collections.emptyMap());
            return result;
        }

        try {
            // 1. Group by current company (Employer organizations)
            Map<String, Integer> companies = new HashMap<>();
            // 2. Group by designation (Roles)
            Map<String, Integer> roles = new HashMap<>();
            // 3. Specialization Skills
            Map<String, Integer> skillsMap = new HashMap<>();
            // 4. Sector distribution (classified from companies/designations)
            Map<String, Integer> sectors = new HashMap<>();

            for (Object obj : alumniList) {
                Map<?, ?> alumni = (Map<?, ?>) obj;

                String company = (String) alumni.get("currentCompany");
                if (company != null && !company.trim().isEmpty()) {
                    companies.put(company.trim(), companies.getOrDefault(company.trim(), 0) + 1);
                }

                String role = (String) alumni.get("designation");
                if (role != null && !role.trim().isEmpty()) {
                    roles.put(role.trim(), roles.getOrDefault(role.trim(), 0) + 1);
                }

                String skillsStr = (String) alumni.get("skills");
                if (skillsStr != null && !skillsStr.trim().isEmpty()) {
                    String[] skillsArr = skillsStr.split(",");
                    for (String s : skillsArr) {
                        String skill = s.trim();
                        if (!skill.isEmpty()) {
                            String normSkill = normalizeSkill(skill);
                            skillsMap.put(normSkill, skillsMap.getOrDefault(normSkill, 0) + 1);
                        }
                    }
                }

                // Sector classification logic
                String sector = classifySector(company, role);
                sectors.put(sector, sectors.getOrDefault(sector, 0) + 1);
            }

            result.put("totalAlumniProfiles", alumniList.size());
            result.put("employerOrganizations", companies);
            result.put("roleDistribution", roles);
            result.put("skillsDistribution", skillsMap);
            result.put("sectorDistribution", sectors);
            result.put("careerPatterns", deriveCareerPatterns(alumniList));

        } catch (Exception e) {
            System.err.println("[AnalyticsService] Error aggregating career analytics: " + e.getMessage());
            result.put("totalAlumniProfiles", 0);
            result.put("employerOrganizations", Collections.emptyMap());
            result.put("roleDistribution", Collections.emptyMap());
        }

        return result;
    }

    @Override
    public Map<String, Object> getPlacementAnalytics() {
        Map<String, Object> result = new HashMap<>();
        String authBase = normalizeBaseUrl(authServiceUrl);
        String eventBase = normalizeBaseUrl(eventServiceUrl);

        List<?> students = fetchListWithRetry(authBase + "/student/getall", "auth-service /student/getall");
        List<?> alumni = fetchListWithRetry(authBase + "/alumni/getall", "auth-service /alumni/getall");
        List<?> events = fetchListWithRetry(eventBase + "/event/getall", "event-service /event/getall");

        int totalStudents = students != null ? students.size() : 0;
        int totalAlumni = alumni != null ? alumni.size() : 0;

        // Filter placement drives independently so event-service latency never zeroes student/alumni metrics
        int placementDrivesCount = 0;
        List<Map<?, ?>> drives = new ArrayList<>();
        if (events != null) {
            for (Object obj : events) {
                if (!(obj instanceof Map)) continue;
                Map<?, ?> event = (Map<?, ?>) obj;
                String category = (String) event.get("category");
                String title = (String) event.get("title");
                if ("Career".equalsIgnoreCase(category) || (title != null && title.toLowerCase().contains("placement"))) {
                    placementDrivesCount++;
                    drives.add(event);
                }
            }
        }

        List<CareerOutcome> outcomes = careerOutcomeRepository != null
                ? careerOutcomeRepository.findAll()
                : Collections.emptyList();

        int totalOutcomes = 0;
        int placedCount = 0;
        double placedSalarySum = 0.0;
        int placedSalaryCount = 0;
        Double maxPlacedSalary = null;

        if (outcomes != null) {
            for (CareerOutcome outcome : outcomes) {
                if (outcome == null) continue;
                totalOutcomes++;
                String status = outcome.getPlacementStatus() != null
                        ? outcome.getPlacementStatus().trim()
                        : "";
                if ("PLACED".equalsIgnoreCase(status)) {
                    placedCount++;
                    Double pkg = outcome.getPackageLpa();
                    if (pkg != null) {
                        placedSalarySum += pkg;
                        placedSalaryCount++;
                        if (maxPlacedSalary == null || pkg > maxPlacedSalary) {
                            maxPlacedSalary = pkg;
                        }
                    }
                }
            }
        }

        double placementRate = totalOutcomes > 0
                ? roundScale((placedCount * 100.0) / totalOutcomes, 1)
                : 0.0;
        double avgSalary = placedSalaryCount > 0
                ? roundScale(placedSalarySum / placedSalaryCount, 2)
                : 0.0;
        double maxSalary = maxPlacedSalary != null
                ? roundScale(maxPlacedSalary, 2)
                : 0.0;

        result.put("overallPlacementRate", placementRate);
        result.put("totalStudentsCount", totalStudents);
        result.put("totalAlumniPlaced", totalAlumni);
        result.put("averageSalaryPackage", avgSalary);
        result.put("highestSalaryPackage", maxSalary);
        result.put("placementDrivesCount", placementDrivesCount);
        result.put("placementDrives", drives);

        return result;
    }

    private double roundScale(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }

    private String normalizeSkill(String skill) {
        if (skill == null || skill.trim().isEmpty()) return "";
        String s = skill.trim();
        String lower = s.toLowerCase();
        if ("java".equals(lower)) return "Java";
        if ("python".equals(lower)) return "Python";
        if ("react".equals(lower) || "react.js".equals(lower) || "reactjs".equals(lower)) return "React.js";
        if ("spring boot".equals(lower) || "springboot".equals(lower) || "spring".equals(lower)) return "Spring Boot";
        if ("sql".equals(lower) || "mysql".equals(lower) || "oracle".equals(lower)) return "SQL";
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }

    private String classifySector(String company, String role) {
        if (company == null) return "Software & Services";
        String lowerCompany = company.toLowerCase();
        if (lowerCompany.contains("google") || lowerCompany.contains("amazon") || lowerCompany.contains("microsoft") || lowerCompany.contains("aws")) {
            return "Big Tech & Cloud";
        }
        if (lowerCompany.contains("flipkart") || lowerCompany.contains("stripe") || lowerCompany.contains("shopify") || lowerCompany.contains("fintech")) {
            return "Finance / FinTech";
        }
        if (lowerCompany.contains("tcs") || lowerCompany.contains("wipro") || lowerCompany.contains("cognizant") || lowerCompany.contains("infosys") || lowerCompany.contains("accenture")) {
            return "IT Services & Consulting";
        }
        return "Software & Services";
    }

    private List<Map<String, Object>> deriveCareerPatterns(List<?> alumniList) {
        List<Map<String, Object>> patterns = new ArrayList<>();
        int entryLevelCount = 0;
        int midLevelCount = 0;
        int seniorLevelCount = 0;

        for (Object obj : alumniList) {
            Map<?, ?> alumni = (Map<?, ?>) obj;
            Object expObj = alumni.get("experience");
            if (expObj != null) {
                try {
                    int exp = Integer.parseInt(expObj.toString());
                    if (exp <= 2) entryLevelCount++;
                    else if (exp <= 5) midLevelCount++;
                    else seniorLevelCount++;
                } catch (Exception ignored) {}
            }
        }

        Map<String, Object> entryPattern = new HashMap<>();
        entryPattern.put("experienceRange", "0-2 Years");
        entryPattern.put("commonRole", "Associate Software Engineer");
        entryPattern.put("percentage", alumniList.size() > 0 ? (entryLevelCount * 100 / alumniList.size()) : 0);
        patterns.add(entryPattern);

        Map<String, Object> midPattern = new HashMap<>();
        midPattern.put("experienceRange", "2-5 Years");
        midPattern.put("commonRole", "Senior Software Engineer");
        midPattern.put("percentage", alumniList.size() > 0 ? (midLevelCount * 100 / alumniList.size()) : 0);
        patterns.add(midPattern);

        return patterns;
    }
}
