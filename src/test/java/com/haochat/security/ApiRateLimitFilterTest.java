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
            MockHttpServletResponse response = invoke(filter, chain);
            assertThat(response.getStatus()).isEqualTo(204);
        }
        MockHttpServletResponse limited = invoke(filter, chain);

        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getHeader("Retry-After")).isEqualTo("60");
        assertThat(limited.getContentAsString()).contains("RATE_LIMITED").doesNotContain("password");
    }

    private MockHttpServletResponse invoke(ApiRateLimitFilter filter, FilterChain chain) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/identity/login");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }
}
