package com.store.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SpaForwardController {

    @GetMapping(value = {
            "/login",
            "/scan",
            "/admin",
            "/admin/**",
            "/billing",
            "/billing/**",
            "/scanner",
            "/inventory",
            "/products"
    })
    public String forwardSpaRoutes() {
        return "forward:/index.html";
    }
}
