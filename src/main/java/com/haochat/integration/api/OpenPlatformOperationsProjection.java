package com.haochat.integration.api;

/** Redacted, low-cardinality projection for operations dashboards. */
public interface OpenPlatformOperationsProjection {
    Status snapshot();

    record Status(long applications, long activeApplications, long webhooks, long activeWebhooks,
            long bots, long activeBotInstallations, long retryingDeliveries, long deadLetters) { }
}
