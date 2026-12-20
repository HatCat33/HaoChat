# HC-RTC-MEDIA-002 migration, compatibility and rollback

V39 is additive after V38. It adds video/telemetry policy fields, media state needed by audio/video calls, and bounded quality/failure samples. Existing calls and tenants receive safe defaults; omitted media kind remains AUDIO for old clients.

Before deployment, back up PostgreSQL, rehearse V38-to-V39, verify video is disabled unless explicitly approved, and keep the Android/server media engine disabled until TURN/TLS and engine evidence exists. `rtc.signaling.v1` remains compatible; unknown media fields are ignored by old clients.

Rollback first disables tenant video and quality telemetry and sets `HAOCHAT_RTC_ADAPTER=disabled`. Application code may roll back while V39 data remains. If physical schema reversal is required, restore the pre-upgrade backup. Do not delete or rewrite migration 39 or Flyway history.

No media binary was added. Production enablement remains blocked on current license/CVE/SBOM review, public TURN/TLS, two devices on separate networks, weak-network and Bluetooth/OEM lifecycle evidence.
