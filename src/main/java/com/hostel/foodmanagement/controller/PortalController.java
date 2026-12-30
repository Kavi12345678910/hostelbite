package com.hostel.foodmanagement.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.security.SecurityConfig;
import com.hostel.foodmanagement.service.DashboardService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
public class PortalController {
    static void navigation(Account account,Model model,String section) {
        model.addAttribute("role",account.getRole().name().toLowerCase(java.util.Locale.ROOT));
        model.addAttribute("name",account.getFullName());
        model.addAttribute("email",account.getEmail());
        model.addAttribute("section",section);
    }
    private final DashboardService dashboards;

    public PortalController(DashboardService dashboards) {
        this.dashboards = dashboards;
    }

    @GetMapping({"/", "/login"})
    public String login(Authentication authentication) {
        return authentication == null ? "auth/login" : "redirect:" + SecurityConfig.home(authentication);
    }

    @GetMapping({"/admin/dashboard", "/student/dashboard", "/staff/dashboard"})
    public String dashboard(@RequestAttribute Account account, @RequestParam(defaultValue="7") int days,
                            Model model) throws JsonProcessingException {
        var view = dashboards.load(account, days);
        model.addAllAttributes(view);
        return view.get("role") + "/dashboard";
    }
}
