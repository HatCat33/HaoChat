package com.haochat.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class MetricsTokenFilterTest {
    private static final String TOKEN = "metrics-token-at-least-thirty-two-characters";

    @Test
    void rejectsMissingTokenWithoutAuthenticationDetails() throws Exception {
        MetricsTokenFilter filter = new MetricsTokenFilter(TOKEN);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/prometheus");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, passThrough());

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    void permitsDedicatedBearerToken() throws Exception {
        MetricsTokenFilter filter = new MetricsTokenFilter(TOKEN);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/prometheus");
        request.addHeader("Authorization", "Bearer " + TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, passThrough());

        assertThat(response.getStatus()).isEqualTo(204);
    }

    private FilterChain passThrough() {
        return (request, response) -> ((jakarta.servlet.http.HttpServletResponse) response).setStatus(204);
    }
}
