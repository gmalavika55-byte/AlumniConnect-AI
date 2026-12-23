package com.alumniconnect.mentorship.client;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import com.alumniconnect.mentorship.dto.AIMatchingRequest;
import com.alumniconnect.mentorship.dto.AIMatchingResponse;

@Component
public class AIMatchingClient {

    @Autowired
    private RestTemplate restTemplate;

    @Value("${ai.service.url:http://localhost:8000}")
    private String aiServiceUrl;

    public AIMatchingResponse getRecommendations(AIMatchingRequest request) {
        String base = aiServiceUrl == null ? "" : aiServiceUrl.trim().replaceAll("/+$", "");
        String targetUrl = base + "/ai/match";

        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                AIMatchingResponse response = restTemplate.postForObject(targetUrl, request, AIMatchingResponse.class);
                if (response != null && response.getRecommendations() != null) {
                    return response;
                }
            } catch (HttpServerErrorException | ResourceAccessException e) {
                if (attempt < 2) {
                    System.err.println("[AIMatchingClient] Transient failure invoking AI service (" + base + "): " + e.getMessage() + "; retrying...");
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    continue;
                }
                System.err.println("[AIMatchingClient] Error invoking Python AI matching service (" + base + "): " + e.getMessage());
            } catch (Exception e) {
                System.err.println("[AIMatchingClient] Error invoking Python AI matching service (" + base + "): " + e.getMessage());
                break;
            }
        }

        // Graceful fallback if Python AI service is down
        return new AIMatchingResponse(java.util.Collections.emptyList());
    }
}
