package com.hostel.foodmanagement.scheduler;

import com.hostel.foodmanagement.service.MealService;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@Profile("!test")
public class MealScheduler {
    private final MealService meals;
    public MealScheduler(MealService meals) { this.meals=meals; }

    @Scheduled(fixedDelay=30000)
    public void reconcile() { meals.processSessions(); }
}
