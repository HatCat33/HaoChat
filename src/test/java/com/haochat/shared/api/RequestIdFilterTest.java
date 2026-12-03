package com.haochat.shared.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = com.haochat.system.api.EchoController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE,
                classes = {com.haochat.identity.AuthTokenFilter.class,
                        com.haochat.security.ApiRateLimitFilter.class}))
@Import({GlobalExceptionHandler.class, RequestIdFilter.class, RequestIdFilterTest.QueryParameterController.class})
class RequestIdFilterTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void preservesSafeRequestIdAndReturnsItInValidationError() throws Exception {
        String requestId = "acceptance-request-001";

        mockMvc.perform(post("/api/v1/system/echo")
                        .header(RequestIdFilter.REQUEST_ID_HEADER, requestId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(RequestIdFilter.REQUEST_ID_HEADER, requestId))
                .andExpect(jsonPath("$.code").value("REQUEST_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.violations[0].field").value("message"));
    }

    @Test
    void replacesUnsafeRequestId() throws Exception {
        String responseRequestId = mockMvc.perform(post("/api/v1/system/echo")
                        .header(RequestIdFilter.REQUEST_ID_HEADER, "unsafe\r\nvalue")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader(RequestIdFilter.REQUEST_ID_HEADER);

        assertThat(responseRequestId).isNotBlank().doesNotContain("\r", "\n");
    }

    @Test
    void returnsStructuredNotFoundForUnknownPath() throws Exception {
        String requestId = "acceptance-not-found-001";

        mockMvc.perform(get("/definitely-not-found")
                        .header(RequestIdFilter.REQUEST_ID_HEADER, requestId))
                .andExpect(status().isNotFound())
                .andExpect(header().string(RequestIdFilter.REQUEST_ID_HEADER, requestId))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("请求的资源不存在"))
                .andExpect(jsonPath("$.requestId").value(requestId));
    }

    @Test
    void returnsStructuredMethodNotAllowedForUnsupportedMethod() throws Exception {
        String requestId = "acceptance-method-001";

        mockMvc.perform(get("/api/v1/system/echo")
                        .header(RequestIdFilter.REQUEST_ID_HEADER, requestId))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(RequestIdFilter.REQUEST_ID_HEADER, requestId))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("请求方法不受支持"))
                .andExpect(jsonPath("$.requestId").value(requestId));
    }

    @Test
    void returnsBadRequestWhenRequiredQueryParameterIsMissing() throws Exception {
        String requestId = "acceptance-missing-query-001";

        mockMvc.perform(get("/test/query-parameters")
                        .param("date", "2026-12-02")
                        .param("userId", "ef3f49dc-b5c5-4acf-acba-565222def932")
                        .header(RequestIdFilter.REQUEST_ID_HEADER, requestId))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(RequestIdFilter.REQUEST_ID_HEADER, requestId))
                .andExpect(jsonPath("$.code").value("REQUEST_PARAMETER_INVALID"))
                .andExpect(jsonPath("$.message").value("查询参数错误"))
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.violations[0].field").value("from"))
                .andExpect(jsonPath("$.violations[0].message").value("必填查询参数缺失"));
    }

    @Test
    void returnsBadRequestWhenDateQueryParameterHasWrongFormat() throws Exception {
        mockMvc.perform(get("/test/query-parameters")
                        .param("from", "not-a-date")
                        .param("date", "2026-12-02")
                        .param("userId", "ef3f49dc-b5c5-4acf-acba-565222def932"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_PARAMETER_INVALID"))
                .andExpect(jsonPath("$.violations[0].field").value("from"))
                .andExpect(jsonPath("$.violations[0].message").value("参数格式错误，应为 YYYY-MM-DD 日期"));
    }

    @Test
    void returnsBadRequestWhenUuidQueryParameterHasWrongFormat() throws Exception {
        mockMvc.perform(get("/test/query-parameters")
                        .param("from", "2026-12-01")
                        .param("date", "2026-12-02")
                        .param("userId", "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_PARAMETER_INVALID"))
                .andExpect(jsonPath("$.violations[0].field").value("userId"))
                .andExpect(jsonPath("$.violations[0].message").value("参数格式错误，应为 UUID"));
    }

    @RestController
    static class QueryParameterController {
        @GetMapping("/test/query-parameters")
        String queryParameters(@RequestParam java.time.LocalDate from,
                @RequestParam java.time.LocalDate date,
                @RequestParam java.util.UUID userId) {
            return "ok";
        }
    }
}
