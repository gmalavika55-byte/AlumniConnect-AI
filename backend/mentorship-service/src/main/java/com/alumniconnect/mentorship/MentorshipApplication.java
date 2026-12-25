package com.alumniconnect.mentorship;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestTemplate;

import java.util.List;

@SpringBootApplication
public class MentorshipApplication {

    @Value("${gateway.internal-secret:}")
    private String gatewayInternalSecret;

    public static void main(String[] args) {
        SpringApplication.run(MentorshipApplication.class, args);
    }

    @Bean
    @Primary
    public RestTemplate restTemplate() {
        return buildInternalRestTemplate(5000, 20000);
    }

    @Bean(name = "profileRestTemplate")
    public RestTemplate profileRestTemplate() {
        return buildInternalRestTemplate(2500, 5500);
    }

    private RestTemplate buildInternalRestTemplate(int connectTimeoutMs, int readTimeoutMs) {
        org.springframework.http.client.SimpleClientHttpRequestFactory factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        RestTemplate restTemplate = new RestTemplate(factory);
        restTemplate.setInterceptors(List.of((request, body, execution) -> {
            request.getHeaders().set("X-Gateway-Secret", gatewayInternalSecret);
            request.getHeaders().set("X-Internal-Service", "true");
            return execution.execute(request, body);
        }));
        return restTemplate;
    }
}
