package com.abhay.routewarden.management.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The admin console is a React single-page app: React Router changes the address
 * (/routes, /api-keys, ...) without asking the server. When the user refreshes one of
 * those pages, the browser does ask the server, so these paths return index.html and
 * React shows the right page.
 *
 * Keep in sync with the routes in admin-ui/src/App.jsx.
 */
@Controller
public class SpaController {

    public static final String[] PAGES = {
            "/login", "/overview", "/organizations", "/routes", "/api-keys",
            "/analytics", "/organization", "/audit"
    };

    @GetMapping({"/login", "/overview", "/organizations", "/routes", "/api-keys",
            "/analytics", "/organization", "/audit"})
    public String page() {
        return "forward:/index.html";
    }
}
