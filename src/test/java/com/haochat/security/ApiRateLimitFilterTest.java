package com.haochat.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class ApiRateLimitFilterTest {

    @Test
    void loginLimitReturnsStructured429AndRetryAfter() throws Exception {
        ApiRateLimitFilter filter = new ApiRateLimitFilter(mock(StringRedisTemplate.class),
                JsonMapper.builder().build(), "memory", true);
        FilterChain chain = (request, response) -> ((MockHttpServletResponse) response).setStatus(204);

        for (int attempt = 1; attempt <= 10; attempt++) {
            MockHttpServletResponse response = invoke(filter, chain, "POST", "/api/v1/identity/login");
            assertThat(response.getStatus()).isEqualTo(204);
        }
        MockHttpServletResponse limited = invoke(filter, chain, "POST", "/api/v1/identity/login");

        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getHeader("Retry-After")).isEqualTo("60");
        assertThat(limited.getContentAsString()).contains("RATE_LIMITED").doesNotContain("password");
    }

    @Test
    void mobileAdminProjectionIsRateLimited() throws Exception {
        ApiRateLimitFilter filter = new ApiRateLimitFilter(mock(StringRedisTemplate.class),
                JsonMapper.builder().build(), "memory", true);
        FilterChain chain = (request, response) -> ((MockHttpServletResponse) response).setStatus(204);

        for (int attempt = 1; attempt <= 30; attempt++) {
            assertThat(invoke(filter, chain, "GET", "/api/v1/admin/operations/mobile-summary").getStatus())
                    .isEqualTo(204);
        }
        assertThat(invoke(filter, chain, "GET", "/api/v1/admin/operations/mobile-summary").getStatus())
                .isEqualTo(429);
    }

    @Test
    void pollCreationVersionsShareTheSameBudget() throws Exception {
        for (int retry = 0; retry < 2; retry++) {
            ApiRateLimitFilter filter = new ApiRateLimitFilter(mock(StringRedisTemplate.class),
                    JsonMapper.builder().build(), "memory", true);
            FilterChain chain = (request, response) -> ((MockHttpServletResponse) response).setStatus(204);
            long bucket = java.time.Instant.now().getEpochSecond() / 60;
            MockHttpServletResponse last = null;
            for (int attempt = 0; attempt <= 20; attempt++) {
                last = invoke(filter, chain, "POST", "/api/v" + (attempt % 2 + 1) + "/groups/example/polls");
            }
            if (bucket != java.time.Instant.now().getEpochSecond() / 60) continue;
            assertThat(last.getStatus()).isEqualTo(429);
            assertThat(last.getHeader("Retry-After")).isEqualTo("60");
            return;
        }
        throw new AssertionError("Could not complete the bounded rate-limit sample in a single window");
    }

    private MockHttpServletResponse invoke(ApiRateLimitFilter filter, FilterChain chain, String method, String path)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }
}
