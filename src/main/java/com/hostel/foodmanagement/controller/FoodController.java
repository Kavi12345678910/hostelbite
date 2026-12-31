package com.hostel.foodmanagement.controller;

import com.hostel.foodmanagement.dto.FoodEntry;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.service.*;
import com.hostel.foodmanagement.service.FoodService.Period;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class FoodController {
    private final FoodService food;
    private final ReportExport export;
    private final Clock clock;
    public FoodController(FoodService food,ReportExport export,Clock clock) {
        this.food=food;
        this.export=export;
        this.clock=clock;
    }

    @GetMapping("/staff/food")
    String log(@RequestAttribute Account account,@RequestParam(required=false) LocalDate date,Model model) {
        PortalController.navigation(account,model,"food");
        var today=LocalDate.now(clock);
        if (date==null) date=today;
        model.addAttribute("today",today);
        model.addAttribute("date",date);
        model.addAttribute("report",food.report(date,Period.DAILY,""));
        return "staff/food";
    }

    @PostMapping("/staff/food")
    String save(@RequestAttribute Account account,@Valid @ModelAttribute FoodEntry entry,BindingResult errors,
                RedirectAttributes flash) {
        if (entry.date()!=null) flash.addAttribute("date",entry.date());
        if (errors.hasErrors()) flash.addFlashAttribute("problem","Use non-negative kilograms with up to three decimal places and notes up to 500 characters.");
        else try {
            food.save(account.getUserId(),entry);
            flash.addFlashAttribute("success","Food log saved.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("problem",e.getMessage());
        }
        return "redirect:/staff/food";
    }

    @GetMapping("/admin/reports")
    String reports(@RequestAttribute Account account,@RequestParam(required=false) LocalDate date,
                   @RequestParam(defaultValue="WEEKLY") Period period,@RequestParam(defaultValue="") String meal,Model model) {
        PortalController.navigation(account,model,"reports");
        if (date==null) date=LocalDate.now(clock);
        model.addAttribute("date",date);
        model.addAttribute("period",period.name());
        model.addAttribute("types",food.types());
        model.addAttribute("report",food.report(date,period,meal));
        return "admin/reports";
    }

    @GetMapping("/admin/reports/{format:pdf|xlsx}")
    ResponseEntity<byte[]> download(@PathVariable String format,@RequestParam LocalDate date,
                                    @RequestParam Period period,@RequestParam(defaultValue="") String meal) throws IOException {
        if (!meal.isEmpty() && !food.types().contains(meal)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var report=food.report(date,period,meal);
        boolean pdf=format.equals("pdf");
        return ResponseEntity.ok().contentType(pdf?MediaType.APPLICATION_PDF:
                MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"HostelBite-"+report.from()+"-"+report.to()+"."+format+"\"")
                .body(pdf?export.pdf(report):export.excel(report));
    }
}
