package com.hostel.foodmanagement.controller;

import com.hostel.foodmanagement.dto.SelectionForm;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.service.MealService;
import java.time.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class MealController {
    private final MealService meals;
    private final Clock clock;
    public MealController(MealService meals,Clock clock) { this.meals=meals; this.clock=clock; }

    @GetMapping("/student/selection")
    String selection(@RequestAttribute Account account,@RequestParam(required=false) LocalDate date,Model model) {
        PortalController.navigation(account,model,"selection");
        model.addAllAttributes(meals.selection(account.getUserId(),date));
        return "student/selection";
    }

    @PostMapping("/student/selection")
    String save(@RequestAttribute Account account,@ModelAttribute SelectionForm form,BindingResult errors,RedirectAttributes flash) {
        try {
            if (errors.hasErrors()) throw new IllegalArgumentException("Invalid selection. Please try again.");
            int count=meals.save(account.getUserId(),form);
            flash.addFlashAttribute("success",count==0?"Your choices are already up to date.":"Saved your meal choices for "+form.date()+".");
        } catch (IllegalArgumentException ex) { flash.addFlashAttribute("problem",ex.getMessage()); }
        if (form.date()!=null) flash.addAttribute("date",form.date().toString());
        return "redirect:/student/selection";
    }

    @GetMapping("/student/history")
    String history(@RequestAttribute Account account,@RequestParam(required=false) @DateTimeFormat(pattern="uuuu-MM") YearMonth month,
                   @RequestParam(required=false) LocalDate date,@RequestParam(required=false) Long type,Model model) {
        PortalController.navigation(account,model,"history");
        model.addAttribute("weekdays",java.util.List.of("Mo","Tu","We","Th","Fr","Sa","Su"));
        model.addAttribute("states",java.util.List.of("COLLECTED","MISSED","SELECTED","SKIPPED"));
        model.addAttribute("type",type);
        model.addAttribute("date",date);
        model.addAllAttributes(meals.history(account.getUserId(),month,date,type));
        return "student/history";
    }

    @GetMapping({"/staff/demand","/staff/attendance","/admin/attendance"})
    String roster(@RequestAttribute Account account,@RequestParam(required=false) LocalDate date,
                  @RequestParam(required=false) Long type,@RequestParam(defaultValue="") String filter,
                  @RequestParam(defaultValue="") String q,jakarta.servlet.http.HttpServletRequest request,Model model) {
        boolean attendance=request.getRequestURI().endsWith("/attendance");
        PortalController.navigation(account,model,attendance?"attendance":"demand");
        if (date==null) date=LocalDate.now(clock);
        model.addAttribute("date",date);
        model.addAttribute("type",type);
        model.addAttribute("attendance",attendance);
        model.addAttribute("filter",filter);
        model.addAttribute("q",q);
        model.addAllAttributes(meals.roster(date,type,attendance,filter,q));
        return "staff/roster";
    }
}
