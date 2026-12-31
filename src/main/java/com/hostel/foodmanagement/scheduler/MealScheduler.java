package com.hostel.foodmanagement.scheduler;

import com.hostel.foodmanagement.service.MealService;
import com.hostel.foodmanagement.service.NotificationService;
import com.hostel.foodmanagement.repository.CollectionRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@Profile("!test")
public class MealScheduler {
    private final MealService meals;
    private final CollectionRepository codes;
    private final Clock clock;
    private final NotificationService notifications;
    public MealScheduler(MealService meals,CollectionRepository codes,Clock clock,NotificationService notifications) {
        this.meals=meals;
        this.codes=codes;
        this.clock=clock;
        this.notifications=notifications;
    }

    @Scheduled(fixedDelay=30000)
    public void reminders() { notifications.dispatch(); }

    @Scheduled(fixedDelay=30000)
    public void reconcile() {
        meals.processSessions();
        codes.expire(LocalDateTime.now(clock));
    }
}
