package com.hostel.foodmanagement.controller;

import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.DeviceRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@ConditionalOnProperty(name="hostel.push.enabled",havingValue="true")
public class DeviceController {
    private final DeviceRepository devices;
    public DeviceController(DeviceRepository devices) { this.devices=devices; }

    @PostMapping("/notifications/device")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(@RequestAttribute Account account,@RequestParam String token,@RequestParam boolean enabled) {
        if (!token.matches("[A-Za-z0-9_:.=-]{20,2048}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (enabled) devices.register(account.getUserId(),token);
        else devices.remove(account.getUserId(),token);
    }
}
