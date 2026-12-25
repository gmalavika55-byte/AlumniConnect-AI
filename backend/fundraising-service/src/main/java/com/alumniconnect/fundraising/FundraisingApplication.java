package com.alumniconnect.fundraising;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestTemplate;

import java.util.List;

@SpringBootApplication
public class FundraisingApplication {

    @Value("${gateway.internal-secret:}")
    private String gatewayInternalSecret;

    public static void main(String[] args) {
        SpringApplication.run(FundraisingApplication.class, args);
    }

    @Bean
    public RestTemplate restTemplate() {
        org.springframework.http.client.SimpleClientHttpRequestFactory factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(25000);
        RestTemplate restTemplate = new RestTemplate(factory);
        restTemplate.setInterceptors(List.of((request, body, execution) -> {
            request.getHeaders().set("X-Gateway-Secret", gatewayInternalSecret);
            request.getHeaders().set("X-Internal-Service", "true");
            return execution.execute(request, body);
        }));
        return restTemplate;
    }
}
