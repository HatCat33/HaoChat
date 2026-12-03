package com.haochat.organization;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class OrganizationAdminPageController {

    @GetMapping("/admin/organization")
    String organizationAdmin() {
        return "forward:/admin/organization.html";
    }
}
