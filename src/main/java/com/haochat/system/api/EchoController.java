package com.haochat.system.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
public class EchoController {

    private final Environment environment;

    public EchoController(Environment environment) {
        this.environment = environment;
    }

    @PostMapping("/echo")
    Map<String, String> echo(@Valid @RequestBody EchoRequest request, HttpServletRequest http,
            HttpServletResponse response) {
        if (TunnelEligibility.permits(environment, http.getHeader(TunnelEligibility.HEADER))) {
            response.setHeader(TunnelEligibility.HEADER, TunnelEligibility.VERSION);
        }
        return Map.of("message", request.message());
    }

    record EchoRequest(
            @NotBlank(message = "消息不能为空")
            @Size(max = 100, message = "消息不能超过 100 个字符")
            String message) {
    }
}
