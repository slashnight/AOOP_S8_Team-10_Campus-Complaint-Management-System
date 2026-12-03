package com.campusresolve.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
public class HealthController {

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "CampusResolve Java Spring Boot Backend",
                "javaVersion", System.getProperty("java.version"),
                "timestamp", Instant.now().toString()
        );
    }
}
