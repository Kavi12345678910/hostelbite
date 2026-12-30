package com.hostel.foodmanagement.dto;

import java.time.*;

public record MealPlan(LocalDate date, long type, String meal, Long id, LocalTime start, LocalTime end,
                       LocalDateTime deadline, LocalTime qrStart, LocalTime qrEnd, String state,
                       String publication, String items, String description, String revision) {
    public boolean published() { return "PUBLISHED".equals(publication); }
    public boolean available() { return published() && !"DISABLED".equals(state) && !"CANCELLED".equals(state); }
    public boolean editable(LocalDateTime now) {
        if (id==null) return date.atTime(23,58).isAfter(now);
        return date.atTime(start).isAfter(now) && !"CLOSED".equals(state) && !"ACTIVE".equals(state);
    }

    public MealPlan suggestedSchedule(LocalDateTime now) {
        if (id!=null || !date.equals(now.toLocalDate()) || !editable(now) || deadline.isAfter(now)) return this;
        var minute=now.withSecond(0).withNano(0);
        var latest=date.atTime(23,58);
        var from=date.atTime(start);
        var until=end;
        if (!from.isAfter(now)) {
            from=minute.plusMinutes(15);
            if (from.isAfter(latest)) from=latest;
            until=from.plusHours(1).toLocalDate().equals(date)?from.plusHours(1).toLocalTime():LocalTime.of(23,59);
        }
        var cutoff=from.minusMinutes(5);
        if (!cutoff.isAfter(now)) cutoff=from;
        return new MealPlan(date,type,meal,null,from.toLocalTime(),until,cutoff,from.toLocalTime(),until,
                state,publication,items,description,revision);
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
