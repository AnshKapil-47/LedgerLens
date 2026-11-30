package com.ledgerlens.controller;

import com.ledgerlens.config.AppProperties;
import com.ledgerlens.dto.AppInfoResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RootController {

    private final AppProperties appProperties;

    public RootController(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @GetMapping("/")
    public AppInfoResponse getAppInfo() {
        return new AppInfoResponse(
                appProperties.getName(),
                appProperties.getVersion(),
                appProperties.getEnvironment(),
                "/api/v1/health"
        );
    }
}
