package com.hostel.foodmanagement.service;

import com.hostel.foodmanagement.dto.MealPlan;
import com.hostel.foodmanagement.dto.SelectionForm;
import com.hostel.foodmanagement.repository.MealRepository;
import com.hostel.foodmanagement.repository.MenuRepository;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MealService {
    private final MealRepository meals;
    private final MenuRepository menus;
    private final Clock clock;

    public MealService(MealRepository meals,MenuRepository menus,Clock clock) {
        this.meals=meals;
        this.menus=menus;
        this.clock=clock;
    }

    private long student(long user) {
        Long id=meals.studentId(user);
        if (id==null) throw new IllegalArgumentException("Ask your administrator to check your student profile.");
        return id;
    }

    public record Option(MealPlan plan,String choice,boolean open,long closes) {}

    @Transactional(readOnly=true)
    public Map<String,Object> selection(long user,LocalDate date) {
        var now=LocalDateTime.now(clock);
        var next=meals.nextDate(now);
        if (date==null) date=next==null?now.toLocalDate():next;
        LocalDate first=date.with(DayOfWeek.MONDAY);
        var choices=meals.decisions(student(user),date);
        List<Option> options=new ArrayList<>();
        for(var p:menus.day(date,null,false)) {
            boolean open=p.available() && "SCHEDULED".equals(p.state()) && now.isBefore(p.deadline());
            options.add(new Option(p,choices.getOrDefault(p.id(),"NONE"),open,
                    p.deadline().atZone(clock.getZone()).toInstant().toEpochMilli()));
        }
        return Map.of("date",date,"first",first,"today",now.toLocalDate(),"options",options,
                "openDates",meals.dates(first,now),"editable",options.stream().anyMatch(Option::open),
                "serverTime",clock.millis());
    }

    @Transactional
    public int save(long user,SelectionForm form) {
        if (form.date()==null || form.session()==null || form.decision()==null || form.original()==null
                || form.session().size()!=form.decision().size() || form.original().size()!=form.session().size()
                || form.session().isEmpty() || form.session().size()>32)
            throw new IllegalArgumentException("Check the submitted meals and try again.");
        long student=student(user);
        Map<Long,Integer> order=new TreeMap<>();
        for (int i=0;i<form.session().size();i++) {
            Long id=form.session().get(i);
            if (id==null || order.put(id,i)!=null) throw new IllegalArgumentException("Duplicate or invalid meal.");
        }
        int changed=0;
        for (var entry:order.entrySet()) {
            long id=entry.getKey();
            int i=entry.getValue();
            String choice=form.decision().get(i);
            String before=form.original().get(i);
            if (Objects.equals(choice,before)) continue;
            if (!"SELECTED".equals(choice) && !"SKIPPED".equals(choice))
                throw new IllegalArgumentException("Choose Select or Skip.");
            var deadline=meals.lockOpenSession(id,form.date());
            if (deadline==null) throw new IllegalArgumentException("A meal is no longer available. Review your choices.");
            String stored=meals.lockChoice(student,id);
            if (!LocalDateTime.now(clock).isBefore(deadline))
                throw new IllegalArgumentException("The selection deadline has passed. No changes were saved.");
            if (choice.equals(stored)) continue;
            if (!stored.equals(before)) throw new IllegalArgumentException("Another tab changed your selection. Review it and retry.");
            meals.choose(student,id,choice);
            changed++;
        }
        return changed;
    }

    @Transactional(readOnly=true)
    public Map<String,Object> history(long user,YearMonth month,LocalDate date,Long type) {
        var today=LocalDate.now(clock);
        if (month==null) month=YearMonth.from(date==null?today:date);
        var rows=meals.history(student(user),month.atDay(1),month.atEndOfMonth(),type);
        Map<Integer,List<String>> calendar=new HashMap<>();
        Map<String,Integer> counts=new HashMap<>();
        List<Map<String,Object>> filtered=new ArrayList<>();
        for (var row:rows) {
            LocalDate day=LocalDate.parse(row.get("day").toString());
            String state=row.get("state").toString();
            calendar.computeIfAbsent(day.getDayOfMonth(),k->new ArrayList<>()).add(state);
            counts.merge(state,1,Integer::sum);
            if (date==null || day.equals(date)) filtered.add(row);
        }
        int collected=counts.getOrDefault("COLLECTED",0);
        int completed=collected+counts.getOrDefault("MISSED",0);
        return Map.of("month",month,"calendar",calendar,"counts",counts,"rows",filtered,
                "types",menus.defaults(),"start",month.atDay(1).getDayOfWeek().getValue(),
                "rate",completed==0?"—":Math.round(100.0*collected/completed)+"%");
    }

    @Transactional(readOnly=true)
    public Map<String,Object> roster(LocalDate date,Long type,boolean attendance,String filter,String q) {
        var rows=meals.roster(date,type);
        var totals=new LinkedHashMap<String,Integer>();
        List<Map<String,Object>> filtered=new ArrayList<>();
        var portions=new LinkedHashMap<String,Integer>();
        for (var p:menus.day(date,type,false)) if (p.available()) portions.put(p.meal(),0);
        String search=q.strip().toLowerCase(Locale.ROOT);
        for (var row:rows) {
            String choice=row.get("choice").toString();
            String state=row.get("state").toString();
            if ("SELECTED".equals(choice)) portions.merge(row.get("meal").toString(),1,Integer::sum);
            if (attendance && "NOT_DUE".equals(state)) continue;
            String key=attendance?state:choice;
            totals.merge(key,1,Integer::sum);
            if (!filter.isBlank() && !key.equals(filter)) continue;
            if ((row.get("name")+" "+row.get("roll")).toLowerCase(Locale.ROOT).contains(search)) filtered.add(row);
        }
        return Map.of("types",menus.defaults(),"rows",filtered,"totals",totals,"portions",portions,
                "states",attendance?List.of("COLLECTED","PENDING","MISSED"):List.of("SELECTED","SKIPPED","NOT_SELECTED"));
    }

    @Transactional
    public void processSessions() {
        LocalDateTime now=LocalDateTime.now(clock);
        for (long id:meals.due(now)) meals.advance(id,now);
    }
}
