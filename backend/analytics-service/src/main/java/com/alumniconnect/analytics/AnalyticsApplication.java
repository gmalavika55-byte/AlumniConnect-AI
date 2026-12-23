package com.alumniconnect.analytics;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestTemplate;

import com.alumniconnect.analytics.service.CareerOutcomeService;

@SpringBootApplication
public class AnalyticsApplication {

    public static void main(String[] args) {
        SpringApplication.run(AnalyticsApplication.class, args);
    }

    @Bean
    public RestTemplate restTemplate() {
        org.springframework.http.client.SimpleClientHttpRequestFactory factory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(25000);
        return new RestTemplate(factory);
    }

    @Bean
    public CommandLineRunner initSeedData(CareerOutcomeService careerOutcomeService) {
        return args -> {
            careerOutcomeService.seedInitialDemoData();
        };
    }
}
