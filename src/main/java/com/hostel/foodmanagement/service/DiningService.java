package com.hostel.foodmanagement.service;

import com.hostel.foodmanagement.dto.DiningForms.*;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DiningService {
    public static final List<String> CATEGORIES=List.of("Food quality","Hygiene","Portion size","Menu",
            "Service timing","Staff conduct","Other");
    private static final List<String> ACTIONS=List.of("IN_PROGRESS","RESOLVED","REJECTED");
    private final DiningRepository dining;
    private final MealRepository meals;
    private final MenuRepository menus;
    private final DirectoryRepository audit;
    private final Clock clock;
    private final NotificationService notices;

    public DiningService(DiningRepository dining,MealRepository meals,MenuRepository menus,
                         DirectoryRepository audit,Clock clock,NotificationService notices) {
        this.dining=dining;
        this.meals=meals;
        this.menus=menus;
        this.audit=audit;
        this.clock=clock;
        this.notices=notices;
    }

    private long student(long user) {
        Long id=meals.studentId(user);
        if (id==null) throw new IllegalArgumentException("An active student profile is required.");
        return id;
    }

    @Transactional
    public long submit(long user,Complaint form) {
        if (!CATEGORIES.contains(form.category())) throw new IllegalArgumentException("Choose a complaint category.");
        long id=dining.create(student(user),form);
        audit.audit(user,"COMPLAINT_SUBMITTED","COMPLAINT",id);
        notices.complaintFiled(user,id);
        return id;
    }

    @Transactional
    public void respond(long admin,long id,Response form) {
        if (!ACTIONS.contains(form.status())) throw new IllegalArgumentException("Choose a valid status.");
        long recipient=dining.update(id,form);
        audit.audit(admin,"COMPLAINT_"+form.status(),"COMPLAINT",id);
        notices.complaintUpdated(admin,recipient,id,form.status(),form.assigned());
    }

    @Transactional
    public void rate(long user,Review review) {
        long id=dining.rate(student(user),review);
        audit.audit(user,"MEAL_RATED","FEEDBACK",id);
    }

    private Map<String,Object> page(List<Map<String,Object>> rows,int number) {
        var result=new HashMap<String,Object>();
        result.put("rows",rows.stream().limit(10).toList());
        result.put("more",rows.size()>10);
        result.put("page",number);
        return result;
    }

    @Transactional(readOnly=true)
    public Map<String,Object> complaints(Account user,String status,String category,String q,int number) {
        var result=page(dining.tickets(user,status,category,q,10L*(number-1)),number);
        result.put("categories",CATEGORIES);
        result.put("actions",ACTIONS);
        result.put("states",List.of("PENDING","IN_PROGRESS","RESOLVED","REJECTED"));
        if (user.getRole()==Account.Role.ADMIN) result.put("team",dining.staff());
        return result;
    }

    @Transactional(readOnly=true)
    public Map<String,Object> feedback(Account account,int days,Long type,int number) {
        Long owner=account.getRole()==Account.Role.STUDENT?student(account.getUserId()):null;
        var today=LocalDate.now(clock);
        var from=days==0?LocalDate.of(1000,1,1):today.minusDays(days-1);
        var result=page(dining.reviews(owner,from,today,type,10L*(number-1)),number);
        if (owner!=null) result.put("available",dining.unreviewed(owner));
        result.put("types",menus.defaults());
        var counts=new long[6];
        var averages=new LinkedHashMap<String,long[]>();
        long total=0,sum=0;
        for (var row:dining.scores(owner,from,today,type)) {
            int rating=((Number)row.get("rating")).intValue();
            long n=((Number)row.get("amount")).longValue();
            counts[rating]+=n;
            total+=n;
            sum+=rating*n;
            var perMeal=averages.computeIfAbsent(row.get("meal").toString(),key->new long[2]);
            perMeal[0]+=rating*n;
            perMeal[1]+=n;
        }
        result.put("total",total);
        result.put("average",total==0?"—":average(sum,total));
        result.put("counts",counts);
        var scores=new LinkedHashMap<String,String>();
        averages.forEach((name,values)->scores.put(name,average(values[0],values[1])));
        result.put("scores",scores);
        return result;
    }

    private String average(long sum,long count) { return String.format(Locale.ROOT,"%.1f",(double)sum/count); }
}
