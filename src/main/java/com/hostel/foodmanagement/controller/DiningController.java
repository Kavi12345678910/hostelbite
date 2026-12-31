package com.hostel.foodmanagement.controller;

import com.hostel.foodmanagement.dto.DiningForms.*;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.service.DiningService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class DiningController {
    private final DiningService service;
    public DiningController(DiningService service) { this.service=service; }

    @GetMapping({"/student/complaints","/admin/complaints","/staff/complaints"})
    String complaints(@RequestAttribute Account account,@RequestParam(defaultValue="") String status,
                      @RequestParam(defaultValue="") String category,@RequestParam(defaultValue="") String q,
                      @RequestParam(defaultValue="1") int page,Model model) {
        PortalController.navigation(account,model,"complaints");
        model.addAttribute("status",status);
        model.addAttribute("category",category);
        model.addAttribute("q",q.strip());
        model.addAllAttributes(service.complaints(account,status,category,q.strip(),Math.max(1,page)));
        return "complaints";
    }

    @PostMapping("/student/complaints")
    String submit(@RequestAttribute Account account,@Valid @ModelAttribute Complaint form,BindingResult errors,
                  RedirectAttributes flash) {
        try {
            if (errors.hasErrors()) throw new IllegalArgumentException("Enter a category, subject and description within the limits.");
            long id=service.submit(account.getUserId(),form);
            flash.addFlashAttribute("success","Complaint #"+id+" submitted. You can track it here.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("problem",e.getMessage());
            flash.addFlashAttribute("draft",form);
        }
        return "redirect:/student/complaints";
    }

    @PostMapping("/admin/complaints/{id}")
    String respond(@RequestAttribute Account account,@PathVariable long id,@Valid @ModelAttribute Response form,
                   BindingResult errors,RedirectAttributes flash) {
        try {
            if (errors.hasErrors()) throw new IllegalArgumentException("Select a status and enter a reply of up to 2,000 characters.");
            service.respond(account.getUserId(),id,form);
            flash.addFlashAttribute("success","Complaint #"+id+" updated. The student has been notified.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("problem",e.getMessage());
        }
        flash.addAttribute("q",id);
        return "redirect:/admin/complaints";
    }

    @GetMapping({"/student/feedback","/admin/feedback","/staff/feedback"})
    String feedback(@RequestAttribute Account account,@RequestParam(defaultValue="0") int days,
                    @RequestParam(required=false) Long type,@RequestParam(defaultValue="1") int page,Model model) {
        PortalController.navigation(account,model,"feedback");
        if (!List.of(7,30,90).contains(days)) days=0;
        model.addAttribute("days",days);
        model.addAttribute("type",type);
        model.addAllAttributes(service.feedback(account,days,type,Math.max(1,page)));
        return "feedback";
    }

    @PostMapping("/student/feedback")
    String rate(@RequestAttribute Account account,@Valid @ModelAttribute Review form,BindingResult errors,
                RedirectAttributes flash) {
        try {
            if (errors.hasErrors()) throw new IllegalArgumentException("Choose a collected meal and a rating from 1 to 5. Comments can be up to 1,500 characters.");
            service.rate(account.getUserId(),form);
            flash.addFlashAttribute("success","Thank you! Your rating has been recorded.");
        } catch (DuplicateKeyException e) {
            flash.addFlashAttribute("problem","You already rated this meal.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("problem",e.getMessage());
            flash.addFlashAttribute("draft",form);
        }
        return "redirect:/student/feedback";
    }
}
