package com.hostel.foodmanagement.controller;

import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.service.NotificationService;
import com.hostel.foodmanagement.service.PushSettings;
import java.util.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/notifications")
public class NotificationController {
    private final NotificationService notes;
    private final PushSettings push;
    public NotificationController(NotificationService notes,PushSettings push) {
        this.notes=notes;
        this.push=push;
    }

    @GetMapping
    String inbox(@RequestAttribute Account account,@RequestParam(defaultValue="false") boolean unread,
                 @RequestParam(defaultValue="") String type,@RequestParam(defaultValue="1") int page,Model model) {
        PortalController.navigation(account,model,"notifications");
        var categories=new LinkedHashMap<String,String>();
        switch (account.getRole()) {
            case STUDENT -> {
                categories.put("SELECTION_DEADLINE","Selection deadline");
                categories.put("MEAL_SERVICE","Meal service");
                categories.put("MENU_CHANGE","Menu update");
                categories.put("COMPLAINT_UPDATE","Complaint reply");
            }
            case STAFF -> categories.put("COMPLAINT_ASSIGNED","Assignment");
            case ADMIN -> categories.put("COMPLAINT_NEW","New complaint");
        }
        model.addAttribute("categories",categories);
        model.addAttribute("push",push.enabled()?push.web():null);
        model.addAllAttributes(notes.inbox(account.getUserId(),unread,type,Math.max(1,page)));
        return "notifications";
    }

    @GetMapping("/unread")
    @ResponseBody
    long unread(@RequestAttribute Account account) { return notes.unread(account.getUserId()); }

    @PostMapping("/{id}/read")
    String mark(@RequestAttribute Account account,@PathVariable long id,@RequestParam boolean seen,
                @RequestParam(defaultValue="false") boolean unread,@RequestParam(defaultValue="") String type,
                @RequestParam(defaultValue="1") int page,RedirectAttributes flash) {
        notes.mark(account.getUserId(),id,seen);
        flash.addAttribute("unread",unread);
        flash.addAttribute("type",type);
        flash.addAttribute("page",unread?1:Math.max(1,page));
        return "redirect:/notifications";
    }

    @PostMapping("/read-all")
    String all(@RequestAttribute Account account,RedirectAttributes flash) {
        notes.markAll(account.getUserId());
        flash.addFlashAttribute("success","All notifications marked as read.");
        return "redirect:/notifications";
    }
}
