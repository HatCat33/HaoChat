package com.haochat.system.operations;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OperationalRequestMetricsFilterTest {
    @Test
    void usesOnlyBoundedSubsystemLabels() {
        assertThat(OperationalRequestMetricsFilter.subsystem("/api/v1/files/private-name.pdf"))
                .isEqualTo("file_document");
        assertThat(OperationalRequestMetricsFilter.subsystem("/api/v1/messages/123"))
                .isEqualTo("messaging");
        assertThat(OperationalRequestMetricsFilter.subsystem("/unknown/tenant-123"))
                .isEqualTo("web");
    }
}
