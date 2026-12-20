package com.haochat.integration;

import com.haochat.shared.api.ApiError;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.haochat.integration")
public class OpenPlatformExceptionHandler {
    @ExceptionHandler(OpenPlatformException.class)
    ResponseEntity<ApiError> handle(OpenPlatformException exception, HttpServletRequest request) {
        String requestId = (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
        return ResponseEntity.status(exception.status()).body(new ApiError(exception.code(), exception.getMessage(),
                requestId, Instant.now(), List.of()));
    }
}
