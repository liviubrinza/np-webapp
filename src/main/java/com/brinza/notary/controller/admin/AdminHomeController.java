package com.brinza.notary.controller.admin;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** {@code /admin} - where every login lands (password and TOTP alike): the calendar, for all roles. */
@Controller
public class AdminHomeController {

    @GetMapping("/admin")
    public String dashboard() {
        return "redirect:/admin/calendar";
    }
}
