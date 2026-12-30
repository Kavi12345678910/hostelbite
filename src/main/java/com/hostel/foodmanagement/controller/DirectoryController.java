package com.hostel.foodmanagement.controller;

import com.hostel.foodmanagement.dto.PersonForm;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.entity.Account.Role;
import com.hostel.foodmanagement.service.DirectoryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.dao.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class DirectoryController {
    private static final String BASE = "/admin/{group:students|staff}";
    private final DirectoryService service;
    public DirectoryController(DirectoryService service) { this.service = service; }

    private Role role(String group) { return group.equals("students") ? Role.STUDENT : Role.STAFF; }

    @ModelAttribute
    void navigation(@RequestAttribute Account account, Model model) {
        PortalController.navigation(account,model,"profile");
    }

    @GetMapping(BASE)
    String list(@PathVariable String group, @RequestParam(defaultValue="") String q,
                @RequestParam(defaultValue="") String hostel, @RequestParam(defaultValue="") String department,
                @RequestParam(defaultValue="") String status,@RequestParam(defaultValue="1") int page,Model model) {
        model.addAttribute("section",group);
        model.addAllAttributes(service.search(role(group),q,hostel,department,status,page));
        return "admin/directory";
    }

    @GetMapping({BASE + "/new",BASE + "/{id}"})
    String edit(@PathVariable String group,@PathVariable(required=false) Long id,Model model) {
        model.addAttribute("section",group);
        model.addAttribute("id",id);
        if (id != null) {
            model.addAttribute("person",service.person(id,role(group)));
            model.addAttribute("history",service.history(id,role(group)));
        } else model.addAttribute("person",new PersonForm("","","","","","","","","",Account.Status.ACTIVE));
        return "admin/person";
    }

    @PostMapping(BASE + "/save")
    String save(@PathVariable String group,@RequestParam(required=false) Long id,
                @Valid @ModelAttribute PersonForm form,BindingResult errors,
                @RequestParam(defaultValue="") String password,@RequestAttribute Account account,
                RedirectAttributes flash,Model model) {
        try {
            if (errors.hasErrors()) throw new IllegalArgumentException("Check the email, phone number and required fields.");
            long saved = service.save(account.getUserId(),role(group),id,form,password);
            flash.addFlashAttribute("success",id==null?"Account created.":"Details saved.");
            return "redirect:/admin/"+group+"/"+saved;
        } catch (IllegalArgumentException | DataIntegrityViolationException ex) {
            model.addAttribute("problem",ex instanceof DataIntegrityViolationException
                    ? "This email, roll number or employee ID is already registered." : ex.getMessage());
            String view = edit(group,id,model);
            model.addAttribute("person",form);
            return view;
        }
    }

    @PostMapping(BASE + "/{id}/reset")
    String reset(@PathVariable String group,@PathVariable long id,@RequestParam String temporary,
                 @RequestAttribute Account account,RedirectAttributes flash) {
        try {
            service.reset(account.getUserId(),role(group),id,temporary);
            flash.addFlashAttribute("success","Password reset. A new password is required at sign-in.");
        } catch (IllegalArgumentException ex) { flash.addFlashAttribute("problem",ex.getMessage()); }
        return "redirect:/admin/"+group+"/"+id;
    }

    @GetMapping("/profile")
    String profile(@RequestAttribute Account account,Model model) {
        model.addAttribute("person",service.person(account.getUserId(),account.getRole()));
        model.addAttribute("required",account.isPasswordChangeRequired());
        return "profile";
    }

    @PostMapping("/profile")
    String contact(@RequestAttribute Account account,@RequestParam String phone,RedirectAttributes flash) {
        try {
            service.phone(account.getUserId(),phone);
            flash.addFlashAttribute("success","Phone number updated.");
        } catch (IllegalArgumentException ex) { flash.addFlashAttribute("problem",ex.getMessage()); }
        return "redirect:/profile";
    }

    @PostMapping("/profile/password")
    String change(@RequestAttribute Account account,@RequestParam String current,@RequestParam String password,
                  @RequestParam String confirm, RedirectAttributes flash,HttpServletRequest request,
                  HttpServletResponse response,Authentication auth) {
        try {
            service.change(account,current,password,confirm);
            new CookieClearingLogoutHandler("remember-me","JSESSIONID").logout(request,response,auth);
            new SecurityContextLogoutHandler().logout(request,response,auth);
            return "redirect:/login?changed";
        } catch (IllegalArgumentException ex) {
            flash.addFlashAttribute("problem",ex.getMessage());
            return "redirect:/profile";
        }
    }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void unknownAccount() {}
}
