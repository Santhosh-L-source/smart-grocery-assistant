package com.store.controller;

import com.store.dto.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lightweight public health check endpoint for uptime monitors (e.g. UptimeRobot).
 */
@RestController
public class HealthController {

    @GetMapping({"/api/health", "/"})
    public ResponseEntity<ApiResponse<Map<String, String>>> health() {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("status", "UP");
        return ResponseEntity.ok(ApiResponse.success("OK", payload));
    }
}
