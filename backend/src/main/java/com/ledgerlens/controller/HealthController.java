package com.ledgerlens.controller;

import com.ledgerlens.config.AppProperties;
import com.ledgerlens.dto.HealthResponse;
import com.ledgerlens.dto.ReadinessResponse;
import com.ledgerlens.health.DatabaseHealthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final AppProperties appProperties;
    private final DatabaseHealthService databaseHealthService;

    public HealthController(AppProperties appProperties, DatabaseHealthService databaseHealthService) {
        this.appProperties = appProperties;
        this.databaseHealthService = databaseHealthService;
    }

    @GetMapping
    public ResponseEntity<HealthResponse> getHealth() {
        HealthResponse response = new HealthResponse(
                "ok",
                appProperties.getName(),
                appProperties.getVersion(),
                appProperties.getEnvironment()
        );
        return ResponseEntity.ok(response);
    }

    @GetMapping("/ready")
    public ResponseEntity<ReadinessResponse> getReadiness() {
        boolean reachable = databaseHealthService.isDatabaseReachable();
        if (!reachable) {
            ReadinessResponse response = new ReadinessResponse(
                    "not_ready",
                    "unavailable",
                    appProperties.getName(),
                    appProperties.getVersion()
            );
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(response);
        }

        ReadinessResponse response = new ReadinessResponse(
                "ready",
                "connected",
                appProperties.getName(),
                appProperties.getVersion()
        );
        return ResponseEntity.ok(response);
    }
}
