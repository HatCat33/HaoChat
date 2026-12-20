package com.haochat.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

class IdentityBootstrapConfigurationTest {

    @Test
    void disabledBootstrapHidesEndpointAndDoesNotInvokeIdentityService() {
        IdentityService service = mock(IdentityService.class);
        IdentityController controller = new IdentityController(service, false,
                "configured-bootstrap-token-at-least-thirty-two-chars");
        IdentityController.BootstrapRequest request = new IdentityController.BootstrapRequest(
                "tenant", "Tenant", "admin", "Administrator", "strong-password-1");

        assertThatThrownBy(() -> controller.bootstrap(request,
                "configured-bootstrap-token-at-least-thirty-two-chars", new MockHttpServletRequest()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(service);
    }
}
