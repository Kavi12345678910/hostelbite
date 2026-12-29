package com.hostel.foodmanagement;

import java.time.Clock;
import java.time.ZoneId;
import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Bean;

// Keep all routes protected without generating a temporary development user.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class HostelFoodApplication {
    private static final ZoneId HOSTEL_ZONE = ZoneId.of("Asia/Kolkata");

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone(HOSTEL_ZONE));
        SpringApplication.run(HostelFoodApplication.class, args);
    }

    @Bean
    Clock hostelClock() {
        return Clock.system(HOSTEL_ZONE);
    }
}
