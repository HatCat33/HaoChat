package com.haochat.security;

import com.haochat.identity.AuthTokenFilter;
import com.haochat.integration.OpenPlatformMachineAuthFilter;
import com.haochat.shared.api.ApiError;
import com.haochat.shared.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    UserDetailsService userDetailsService() {
        return new InMemoryUserDetailsManager();
    }

    @Bean
    FilterRegistrationBean<AuthTokenFilter> disableContainerRegistration(AuthTokenFilter filter) {
        FilterRegistrationBean<AuthTokenFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    FilterRegistrationBean<ApiRateLimitFilter> disableRateLimitContainerRegistration(ApiRateLimitFilter filter) {
        FilterRegistrationBean<ApiRateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    FilterRegistrationBean<OpenPlatformMachineAuthFilter> disableMachineAuthContainerRegistration(
            OpenPlatformMachineAuthFilter filter) {
        FilterRegistrationBean<OpenPlatformMachineAuthFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    FilterRegistrationBean<MetricsTokenFilter> disableMetricsContainerRegistration(MetricsTokenFilter filter) {
        FilterRegistrationBean<MetricsTokenFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    SecurityFilterChain applicationSecurity(HttpSecurity http, AuthTokenFilter authTokenFilter,
            OpenPlatformMachineAuthFilter machineAuthFilter,
            ApiRateLimitFilter rateLimitFilter, MetricsTokenFilter metricsTokenFilter,
            ObjectMapper objectMapper) throws Exception {
        return http
                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**", "/ws/**"))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/", "/chat", "/attendance", "/admin/**", "/error", "/favicon.ico",
                                "/chat/**", "/attendance/**", "/actuator/health", "/actuator/health/**",
                                "/actuator/info", "/actuator/prometheus", "/ws/chat", "/api/v1/system/echo",
                                "/api/v1/identity/bootstrap", "/api/v1/identity/login",
                                "/api/v1/identity/refresh", "/api/v1/identity/device-challenges/**",
                                "/api/v1/identity/login-policy/**", "/api/v1/identity/verification-logins/**",
                                "/api/v1/open-platform/token",
                                "/api/v1/identity/invitations/*", "/api/v1/identity/invitations/*/accept")
                        .permitAll()
                        .requestMatchers("/actuator/**").authenticated()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint((request, response, cause) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.setCharacterEncoding("UTF-8");
                    String requestId = (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
                    objectMapper.writeValue(response.getOutputStream(), new ApiError("AUTHENTICATION_REQUIRED",
                            "需要登录", requestId, Instant.now(), List.of()));
                }))
                .headers(headers -> headers
                        .contentTypeOptions(contentType -> {})
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(
                                org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .permissionsPolicy(permissions -> permissions.policy(
                                "camera=(), microphone=(), geolocation=(self)")))
                .addFilterBefore(authTokenFilter, AnonymousAuthenticationFilter.class)
                .addFilterBefore(metricsTokenFilter, AuthTokenFilter.class)
                .addFilterBefore(machineAuthFilter, AnonymousAuthenticationFilter.class)
                .addFilterAfter(rateLimitFilter, AuthTokenFilter.class)
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .build();
    }
}
