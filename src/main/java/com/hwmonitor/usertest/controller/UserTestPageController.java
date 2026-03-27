package com.hwmonitor.usertest.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class UserTestPageController {

    @GetMapping({"/usertest", "/usertest/logs/**"})
    public String userTestPage() {
        return "forward:/usertest/index.html";
    }
}
