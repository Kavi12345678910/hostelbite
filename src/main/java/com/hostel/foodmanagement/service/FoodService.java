package com.hostel.foodmanagement.service;

import com.hostel.foodmanagement.dto.FoodEntry;
import com.hostel.foodmanagement.repository.*;
import com.hostel.foodmanagement.repository.FoodRepository.Meal;
import jakarta.validation.Valid;
import java.math.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
public class FoodService {
    private final FoodRepository food;
    private final DirectoryRepository audit;
    private final Clock clock;
    public FoodService(FoodRepository food,DirectoryRepository audit,Clock clock) {
        this.food=food;
        this.audit=audit;
        this.clock=clock;
    }

    @Transactional
    public void save(long user,@Valid FoodEntry entry) {
        if (entry.date().isAfter(LocalDate.now(clock)) || entry.distributed().compareTo(entry.prepared())>0)
            throw new IllegalArgumentException("Check the date and quantities. Distributed food cannot exceed prepared food.");
        var current=food.lock(entry);
        if (current==null) throw new IllegalArgumentException("Choose a published meal after service closes.");
        if (entry.revision()!=current.revision())
            throw new IllegalArgumentException("This entry changed. Review the latest values and retry.");
        Long staff=food.activeStaff(user);
        if (staff==null) throw new IllegalArgumentException("Active staff profile required.");
        long id=food.save(staff,current.id(),entry);
        audit.audit(user,entry.revision()==0?"FOOD_RECORDED":"FOOD_CORRECTED","FOOD_WASTAGE",id);
    }

    public enum Period { DAILY, WEEKLY, MONTHLY }
    public record Report(LocalDate from,LocalDate to,String meal,List<Meal> rows,
                         int selected,int collected,int missed,int extra,int recorded,
                         BigDecimal prepared,BigDecimal distributed,BigDecimal leftover,BigDecimal waste) {}

    private BigDecimal sum(List<Meal> rows,Function<Meal,BigDecimal> value) {
        return rows.stream().map(value).filter(Objects::nonNull).reduce(BigDecimal::add).orElse(null);
    }

    public List<String> types() { return food.types(); }

    @Transactional(readOnly=true)
    public Report report(LocalDate date,Period period,String meal) {
        LocalDate from=switch (period) {
            case DAILY -> date;
            case WEEKLY -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTHLY -> date.withDayOfMonth(1);
        };
        LocalDate to=switch (period) {
            case DAILY -> date;
            case WEEKLY -> from.plusDays(6);
            case MONTHLY -> from.with(TemporalAdjusters.lastDayOfMonth());
        };
        var rows=food.meals(from,to,meal);
        var prepared=sum(rows,Meal::prepared);
        var leftover=sum(rows,Meal::leftover);
        var percent=prepared==null || prepared.signum()==0?null:
                leftover.movePointRight(2).divide(prepared,1,RoundingMode.HALF_UP);
        return new Report(from,to,meal,rows,rows.stream().mapToInt(Meal::selected).sum(),
                rows.stream().mapToInt(Meal::collected).sum(),rows.stream().mapToInt(Meal::missed).sum(),
                rows.stream().mapToInt(Meal::extra).sum(),(int)rows.stream().filter(r->r.prepared()!=null).count(),
                prepared,sum(rows,Meal::distributed),leftover,percent);
    }
}
