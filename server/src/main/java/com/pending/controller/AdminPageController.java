package com.pending.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class AdminPageController {

    @GetMapping({"/admin", "/admin/"})
    public String dashboardPage() {
        return "forward:/admin/index.html";
    }

    @GetMapping("/admin/users")
    public String usersPage() {
        return "forward:/admin/users.html";
    }
}
