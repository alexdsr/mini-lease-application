package com.clicklease.leasedemoapp.lease.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the React app for its client-side routes, so a browser refresh or a deep link to
 * {@code /applications} or {@code /applications/{id}} loads index.html instead of a 404.
 * Only these routes are forwarded: {@code /api/**} and {@code /mock-bureau/**} keep their real 404s.
 */
@Controller
public class SpaForwardController {

    @GetMapping({"/applications", "/applications/{id}"})
    public String forwardToIndex() {
        return "forward:/index.html";
    }
}
