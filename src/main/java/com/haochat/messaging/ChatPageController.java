package com.haochat.messaging;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ChatPageController {

    @GetMapping({"/", "/chat"})
    String chat() {
        return "forward:/chat/index.html";
    }
}
