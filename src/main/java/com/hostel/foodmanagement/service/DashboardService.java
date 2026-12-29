package com.hostel.foodmanagement.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.DashboardRepository;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DashboardService {
    private final DashboardRepository data;
    private final Clock clock;
    private final ObjectMapper mapper;

    public DashboardService(DashboardRepository data, Clock clock, ObjectMapper mapper) {
        this.data = data;
        this.clock = clock;
        this.mapper = mapper;
    }

    public Map<String,Object> load(Account user, int days) throws JsonProcessingException {
        var model = new HashMap<String,Object>();
        var today = LocalDate.now(clock);
        model.put("today", today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)));
        model.put("name", user.getFullName());
        model.put("email", user.getEmail());
        model.put("role", user.getRole().name().toLowerCase(Locale.ROOT));
        if (user.getRole() == Account.Role.STUDENT) {
            var meals = data.studentMeals(user.getUserId(), today);
            for (var meal : meals) {
                if (meal.get("items") == null) continue;
                meal.put("items", String.join(" · ", mapper.readValue(meal.get("items").toString(), String[].class)));
                var start = LocalDateTime.parse(meal.get("upcoming").toString().replace(' ', 'T'));
                if (start.isAfter(LocalDateTime.now(clock)) && !model.containsKey("next")) {
                    model.put("next", meal.get("meal"));
                    model.put("epoch", start.atZone(clock.getZone()).toInstant().toEpochMilli());
                }
            }
            model.put("meals", meals);
            model.put("student", data.student(user.getUserId(), today));
            model.put("notes", data.inbox(user.getUserId()));
        } else {
            boolean admin = user.getRole() == Account.Role.ADMIN;
            int range = admin && days == 30 ? 30 : 7;
            var from = today.minusDays(range - 1);
            var meals = data.demand(today);
            model.put("meals", meals);
            model.put("current", meals.stream().filter(m -> "ACTIVE".equals(m.get("state"))).findFirst().orElse(null));
            for (String key : List.of("collected","pending","demand")) {
                model.put(key, meals.stream().mapToLong(m -> ((Number)m.get(key)).longValue()).sum());
            }
            model.put("summary", data.summary(admin ? from : today, today));
            model.put("activity", data.activity(admin));
            if (admin) {
                model.put("days", range);
                model.put("trend", data.trend(from, today));
                model.put("complaints", data.complaints());
            }
        }
        return model;
    }
}
