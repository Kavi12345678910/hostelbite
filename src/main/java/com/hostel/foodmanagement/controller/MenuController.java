package com.hostel.foodmanagement.controller;

import com.hostel.foodmanagement.dto.MealPlan;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.service.MenuService;
import org.springframework.beans.factory.annotation.Value;
import java.time.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class MenuController {
    private final MenuService service;
    public MenuController(MenuService service) { this.service=service; }

    @GetMapping({"/admin/menu","/student/menu","/staff/menu"})
    String menu(@RequestAttribute Account account,@RequestParam(required=false) LocalDate date,
                @RequestParam(defaultValue="") String view,Model model) {
        PortalController.navigation(account,model,"menu");
        boolean admin=account.getRole()==Account.Role.ADMIN;
        boolean week=view.isEmpty()?admin:view.equals("week");
        var now=service.now();
        if (date==null) date=now.toLocalDate();
        model.addAttribute("admin",admin);
        model.addAttribute("now",now);
        model.addAttribute("date",date);
        model.addAttribute("first",date.with(DayOfWeek.MONDAY));
        model.addAttribute("week",week);
        model.addAttribute("plan",service.planner(date,week));
        return "menu";
    }

    @GetMapping("/admin/menu/edit")
    String edit(@RequestAttribute Account account,@RequestParam LocalDate date,@RequestParam long type,Model model) {
        PortalController.navigation(account,model,"menu");
        var slot=service.slot(date,type);
        var now=service.now();
        var suggested=slot.suggestedSchedule(now);
        model.addAttribute("slot",suggested);
        model.addAttribute("suggested",!suggested.equals(slot));
        model.addAttribute("editable",slot.editable(now));
        return "admin/meal";
    }

    @PostMapping("/admin/menu")
    String save(@RequestAttribute Account account,@ModelAttribute MealPlan.Edit edit,BindingResult binding,RedirectAttributes flash) {
        if (binding.hasErrors() || edit.date()==null || edit.action()==null) {
            flash.addFlashAttribute("problem","Check the date and times.");
            return "redirect:/admin/menu";
        }
        try {
            service.save(account.getUserId(),edit);
            flash.addFlashAttribute("success","Meal saved for "+edit.date()+".");
        } catch (IllegalArgumentException | DataIntegrityViolationException ex) {
            flash.addFlashAttribute("problem",ex instanceof IllegalArgumentException ? ex.getMessage() : "Conflicting meal. Check the schedule.");
            return "redirect:/admin/menu/edit?date="+edit.date()+"&type="+edit.type();
        }
        return "redirect:/admin/menu?date="+edit.date();
    }

    @PostMapping("/admin/menu/publish")
    String publish(@RequestAttribute Account account,@RequestParam LocalDate date,RedirectAttributes flash) {
        int count=service.publishWeek(account.getUserId(),date);
        flash.addFlashAttribute("success",count+" upcoming drafts published.");
        return "redirect:/admin/menu?date="+date;
    }

    @GetMapping("/admin/timings")
    String timings(@RequestAttribute Account account,Model model,
                   @Value("${hostel.deadline-reminder-minutes}") int deadlineMinutes) {
        PortalController.navigation(account,model,"timings");
        model.addAttribute("deadlineMinutes",deadlineMinutes);
        model.addAttribute("types",service.defaults());
        return "admin/timings";
    }

    @PostMapping("/admin/timings")
    String timings(@RequestAttribute Account account,@ModelAttribute MealPlan.Timing form,BindingResult errors,
                   RedirectAttributes flash) {
        try {
            if (errors.hasErrors()) throw new IllegalArgumentException("Enter all timing values.");
            service.defaults(account.getUserId(),form);
            flash.addFlashAttribute("success","Defaults updated for new meals.");
        } catch (IllegalArgumentException ex) { flash.addFlashAttribute("problem",ex.getMessage()); }
        return "redirect:/admin/timings";
    }
}
