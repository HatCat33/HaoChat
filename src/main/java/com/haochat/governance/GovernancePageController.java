package com.haochat.governance;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class GovernancePageController {
    @GetMapping("/admin/enterprise")
    String enterprise() { return "forward:/admin/governance.html"; }

    @GetMapping("/admin/platform")
    String platform() { return "forward:/admin/governance.html"; }

    @GetMapping("/admin/operations")
    String operations() { return "forward:/admin/governance.html"; }
}
