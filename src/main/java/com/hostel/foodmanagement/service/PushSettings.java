package com.hostel.foodmanagement.service;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@ConfigurationProperties("hostel.push")
public record PushSettings(boolean enabled,String projectId,String apiKey,String appId,String senderId,
                           String vapidKey,String credentials) {
    @Configuration
    @EnableConfigurationProperties(PushSettings.class)
    static class Registration {}

    public Map<String,String> web() {
        return Map.of("projectId",projectId,"apiKey",apiKey,"appId",appId,"messagingSenderId",senderId,"vapidKey",vapidKey);
    }
}
