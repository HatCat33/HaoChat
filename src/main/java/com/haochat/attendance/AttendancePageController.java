package com.haochat.attendance;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class AttendancePageController {
    @GetMapping("/attendance")
    String attendance() { return "forward:/attendance/index.html"; }
}
