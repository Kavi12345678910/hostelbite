package com.hostel.foodmanagement.controller;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.service.CollectionService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalTime;
import jakarta.servlet.http.HttpSession;
import javax.imageio.ImageIO;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class CollectionController {
    private final CollectionService service;
    public CollectionController(CollectionService service) { this.service=service; }

    private boolean staff(Account account) { return account.getRole()==Account.Role.STAFF; }

    @GetMapping({"/student/collection","/staff/collection"})
    String page(@RequestAttribute Account account,@RequestParam(required=false) Long session,Model model) {
        PortalController.navigation(account,model,"collection");
        model.addAttribute("staff",staff(account));
        model.addAllAttributes(service.page(staff(account)?null:account.getUserId(),session));
        return "collection";
    }

    @PostMapping({"/student/collection/code","/staff/collection/code"})
    ResponseEntity<?> code(@RequestAttribute Account account,@RequestParam long session,HttpSession http)
            throws java.io.IOException,com.google.zxing.WriterException {
        try {
            var code=service.issue(account.getUserId(),session,staff(account));
            var matrix=new QRCodeWriter().encode(code.value(),BarcodeFormat.QR_CODE,360,360);
            var image=new BufferedImage(360,360,BufferedImage.TYPE_BYTE_BINARY);
            for (int y=0;y<360;y++) for (int x=0;x<360;x++)
                image.setRGB(x,y,matrix.get(x,y)?0:0xffffff);
            var out=new ByteArrayOutputStream();
            ImageIO.write(image,"png",out);
            if (staff(account)) http.setAttribute("counter:"+session,new Display(code.id(),out.toByteArray()));
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
                    .header("X-Code-Id",Long.toString(code.id()))
                    .header("X-Seconds",Long.toString(code.seconds())).body(out.toByteArray());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    private record Display(long id,byte[] image) {}

    @GetMapping("/staff/collection/display")
    ResponseEntity<byte[]> display(@RequestParam long session,HttpSession http) {
        if (http.getAttribute("counter:"+session) instanceof Display code
                && Long.valueOf(code.id()).equals(service.activeCode(session)))
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                    .header("X-Code-Id",Long.toString(code.id())).body(code.image());
        return ResponseEntity.noContent().build();
    }

    @PostMapping({"/student/collection/scan","/staff/collection/scan"})
    String scan(@RequestAttribute Account account,@RequestParam long session,@RequestParam String token,
                @RequestParam(defaultValue="false") boolean confirmed,RedirectAttributes flash) {
        try {
            if (!staff(account) && !confirmed) throw new IllegalArgumentException("Confirm collection before submitting.");
            flash.addFlashAttribute("success",service.scan(account.getUserId(),session,token,staff(account)));
        } catch (IllegalArgumentException e) { flash.addFlashAttribute("problem",e.getMessage()); }
        return (staff(account)?"redirect:/staff":"redirect:/student")+"/collection?session="+session;
    }

    @PostMapping({"/staff/collection/window","/admin/collection/window"})
    String window(@RequestAttribute Account account,@RequestParam long session,@RequestParam LocalTime start,
                  @RequestParam LocalTime end,RedirectAttributes flash) {
        try {
            service.changeWindow(account.getUserId(),session,start,end,staff(account));
            flash.addFlashAttribute("success","QR validity updated.");
        } catch (IllegalArgumentException e) { flash.addFlashAttribute("problem",e.getMessage()); }
        return staff(account)?"redirect:/staff/collection?session="+session:"redirect:/admin/menu?view=day";
    }

    @PostMapping("/staff/collection/manual")
    String manual(@RequestAttribute Account account,@RequestParam long session,@RequestParam long student,
                  @RequestParam String reason,RedirectAttributes flash) {
        try {
            flash.addFlashAttribute("success",service.manual(account.getUserId(),session,student,reason));
        } catch (IllegalArgumentException e) { flash.addFlashAttribute("problem",e.getMessage()); }
        return "redirect:/staff/collection?session="+session;
    }

    @PostMapping("/staff/collection/revoke")
    String revoke(@RequestAttribute Account account,@RequestParam long session,@RequestParam long code,
                  RedirectAttributes flash) {
        try {
            service.revoke(account.getUserId(),session,code);
            flash.addFlashAttribute("success","That counter code is no longer active.");
        } catch (IllegalArgumentException e) { flash.addFlashAttribute("problem",e.getMessage()); }
        return "redirect:/staff/collection?session="+session;
    }
}
