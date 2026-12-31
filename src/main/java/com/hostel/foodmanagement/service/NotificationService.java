package com.hostel.foodmanagement.service;

import com.hostel.foodmanagement.repository.NotificationRepository;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
    private static final DateTimeFormatter WHEN=DateTimeFormatter.ofPattern("d MMM, h:mm a",Locale.ENGLISH);
    private final NotificationRepository notes;
    private final Clock clock;
    private final int deadlineMinutes;

    public NotificationService(NotificationRepository notes,Clock clock,
                               @Value("${hostel.deadline-reminder-minutes}") int deadlineMinutes) {
        if (deadlineMinutes<1 || deadlineMinutes>1440)
            throw new IllegalArgumentException("Deadline reminders must be between 1 and 1440 minutes.");
        this.notes=notes;
        this.clock=clock;
        this.deadlineMinutes=deadlineMinutes;
    }

    private LocalDateTime now() { return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS); }

    @Transactional
    public void dispatch() {
        var now=now();
        for (var meal:notes.due(now,deadlineMinutes)) {
            var deadlineAlert=meal.deadline().minusMinutes(deadlineMinutes);
            if (!now.isBefore(deadlineAlert) && now.isBefore(meal.deadline())) {
                notes.remind(meal,"SELECTION_DEADLINE","Choose or skip "+meal.name(),
                        "For "+WHEN.format(meal.start())+", choose by "+WHEN.format(meal.deadline())+" IST.",
                        meal.deadline(),deadlineAlert,now);
            }
            var serviceAlert=meal.start().minusMinutes(meal.lead());
            if (!now.isBefore(serviceAlert) && now.isBefore(meal.end())) {
                notes.remind(meal,"MEAL_SERVICE",meal.name()+" reminder",
                        "Your selected meal is served "+WHEN.format(meal.start())+" – "+WHEN.format(meal.end())+" IST.",
                        meal.start(),serviceAlert,now);
            }
        }
    }

    @Transactional
    public void menu(long actor,String title,String message) {
        notes.send(actor,"MENU_CHANGE",title,message,"STUDENT",null,now());
    }

    @Transactional
    public void complaintFiled(long actor,long id) {
        notes.send(actor,"COMPLAINT_NEW","New complaint #"+id,"Review this complaint in the inbox.",
                "ADMIN",null,now());
    }

    @Transactional
    public void complaintUpdated(long actor,long recipient,long id,String state,Long staff) {
        String message="Status: "+state.replace('_',' ').toLowerCase(Locale.ROOT)+". Open Complaints to read the reply.";
        notes.send(actor,"COMPLAINT_UPDATE","Complaint #"+id,message,"STUDENT",recipient,now());
        if (staff!=null)
            notes.send(actor,"COMPLAINT_ASSIGNED","Assigned complaint #"+id,message,"STAFF",notes.staffUser(staff),now());
    }

    public long unread(long user) { return notes.unread(user); }

    @Transactional(readOnly=true)
    public Map<String,Object> inbox(long user,boolean unread,String type,int page) {
        var rows=notes.inbox(user,unread,type,page);
        return Map.of("rows",rows.stream().limit(10).toList(),"more",rows.size()>10,
                "page",page,"unread",unread,"type",type,"count",notes.unread(user),"today",LocalDate.now(clock));
    }

    @Transactional
    public void mark(long user,long id,boolean seen) { notes.mark(user,id,seen); }

    @Transactional
    public void markAll(long user) { notes.markAll(user); }
}
