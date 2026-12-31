package com.hostel.foodmanagement.service;

import com.hostel.foodmanagement.dto.MealPlan;
import com.hostel.foodmanagement.dto.MealPlan.*;
import com.hostel.foodmanagement.repository.DirectoryRepository;
import com.hostel.foodmanagement.repository.MenuRepository;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MenuService {
    private final MenuRepository menus;
    private final DirectoryRepository log;
    private final Clock clock;

    private final NotificationService notices;

    public MenuService(MenuRepository menus,DirectoryRepository log,Clock clock,NotificationService notices) {
        this.menus=menus;
        this.log=log;
        this.clock=clock;
        this.notices=notices;
    }

    public LocalDateTime now() { return LocalDateTime.now(clock); }
    public List<Map<String,Object>> defaults() { return menus.defaults(); }
    public MealPlan slot(LocalDate day,long type) {
        return menus.day(day,type,false).stream().findFirst().orElseThrow(()->new IllegalArgumentException("Unknown meal type."));
    }

    public Map<LocalDate,List<MealPlan>> planner(LocalDate day,boolean week) {
        Map<LocalDate,List<MealPlan>> rows = new LinkedHashMap<>();
        LocalDate first=week?day.with(DayOfWeek.MONDAY):day;
        for (int i=0;i<(week?7:1);i++) {
            LocalDate date=first.plusDays(i);
            rows.put(date,menus.day(date,null,false));
        }
        return rows;
    }

    @Transactional
    public void defaults(long actor,Timing t) {
        if (t.start()==null || t.end()==null || !t.start().isBefore(t.end()) || t.lead()<0 || t.lead()>10080
                || t.reminder()<0 || t.reminder()>1440 || menus.defaults().stream()
                .noneMatch(m -> ((Number)m.get("meal_type_id")).longValue()==t.type()))
            throw new IllegalArgumentException("Check service times, deadline and reminder minutes.");
        menus.defaults(t);
        log.audit(actor,"TIMING_UPDATED","MEAL_TYPE",t.type());
    }

    @Transactional
    public void save(long actor,Edit e) {
        MealPlan old=menus.day(e.date(),e.type(),true).stream().findFirst().orElseThrow(()->new IllegalArgumentException("Unknown meal."));
        if (!old.editable(now())) throw new IllegalArgumentException("Started and historical meals are locked.");
        if (!old.revision().equals(e.revision())) throw new IllegalArgumentException("This slot changed. Reload before editing.");
        if (List.of("CANCEL","DISABLE","ENABLE").contains(e.action())) {
            boolean disabled="DISABLED".equals(old.state());
            if (old.id()==null || "CANCELLED".equals(old.state())
                    || (e.action().equals("ENABLE") && !disabled) || (e.action().equals("DISABLE") && disabled))
                throw new IllegalArgumentException("This change is not available.");
            String state=switch(e.action()){case "CANCEL"->"CANCELLED";case "DISABLE"->"DISABLED";default->"SCHEDULED";};
            menus.status(old.id(),state);
            if (old.published()) notices.menu(actor,old.meal()+" · "+old.date(),"Meal status: "+state.toLowerCase(Locale.ROOT));
            log.audit(actor,"MEAL_"+state,"SESSION",old.id());
            return;
        }
        if ("DISABLED".equals(old.state())) throw new IllegalArgumentException("Enable the session before editing.");
        boolean publish="PUBLISH".equals(e.action());
        if (!publish && (!"DRAFT".equals(e.action()) || old.published()))
            throw new IllegalArgumentException("Save published changes with Publish.");
        if (e.start()==null || e.end()==null || e.qrStart()==null || e.qrEnd()==null || e.deadline()==null
                || !e.date().atTime(e.start()).isAfter(now()) || e.deadline().isAfter(e.date().atTime(e.start()))
                || e.qrStart().isBefore(e.start()) || !e.qrStart().isBefore(e.qrEnd()) || e.qrEnd().isAfter(e.end()))
            throw new IllegalArgumentException("Use a future service, a deadline before service and a QR window inside service hours.");
        List<String> items=Objects.toString(e.items(),"").lines().map(String::strip).filter(s->!s.isBlank()).distinct().toList();
        if (items.isEmpty() || items.size()>30 || items.stream().anyMatch(i->i.length()>100)
                || Objects.toString(e.description(),"").length()>500)
            throw new IllegalArgumentException("Enter 1–30 dishes, up to 100 characters each, and up to 500 characters of notes.");
        long id=menus.schedule(old.id(),e);
        menus.menu(id,items,e.description());
        if (publish) {
            menus.publish(id,actor);
            notices.menu(actor,old.meal()+" · "+e.date(),e.start()+" – "+e.end()+" · "+String.join(", ",items));
        }
        log.audit(actor,publish?"MENU_PUBLISHED":"DRAFT_SAVED","SESSION",id);
    }

    @Transactional
    public int publishWeek(long actor,LocalDate day) {
        var first=day.with(DayOfWeek.MONDAY);
        int count=0;
        for(int i=0;i<7;i++) {
            for(var slot:menus.day(first.plusDays(i),null,true)) {
                if (!"DRAFT".equals(slot.publication()) || !"SCHEDULED".equals(slot.state()) || !slot.editable(now())) continue;
                menus.publish(slot.id(),actor);
                log.audit(actor,"MENU_PUBLISHED","SESSION",slot.id());
                count++;
            }
        }
        if (count>0) notices.menu(actor,"New weekly menu","See "+count+" newly published meals for the week of "+first+".");
        return count;
    }
}
