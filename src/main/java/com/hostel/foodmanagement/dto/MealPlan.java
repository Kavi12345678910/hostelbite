package com.hostel.foodmanagement.dto;

import java.time.*;

public record MealPlan(LocalDate date, long type, String meal, Long id, LocalTime start, LocalTime end,
                       LocalDateTime deadline, LocalTime qrStart, LocalTime qrEnd, String state,
                       String publication, String items, String description, String revision) {
    public boolean published() { return "PUBLISHED".equals(publication); }
    public boolean available() { return published() && !"DISABLED".equals(state) && !"CANCELLED".equals(state); }
    public boolean editable(LocalDateTime now) {
        return date.atTime(start).isAfter(now) && !"CLOSED".equals(state) && !"ACTIVE".equals(state);
    }
    public String badge() {
        if ("DISABLED".equals(state) || "CANCELLED".equals(state)) return state;
        return publication == null ? "EMPTY" : publication;
    }

    public record Edit(LocalDate date, long type, String revision, LocalTime start, LocalTime end,
                       LocalDateTime deadline, LocalTime qrStart, LocalTime qrEnd, String items,
                       String description, String action) {}

    public record Timing(long type, LocalTime start, LocalTime end, int lead, int reminder, boolean enabled) {}
}
