# HC-RTC-MEETING-001 configuration, migration and rollback

`HAOCHAT_RTC_MEETING_ADAPTER=disabled` is the only built-in configuration. It is fail closed. A future audited adapter must implement the supplier-neutral meeting media port and must not place credentials or media content in events or logs.

V40 is additive after V39. Before production, back up PostgreSQL, test V39-to-V40 on a production-like copy, verify every tenant meeting policy is disabled, and validate capacity/index creation. Old clients ignore `rtc.meeting.*` events and recover supported state from REST.

Rollback order is: disable every tenant meeting policy, set the adapter to `disabled`, stop new commands, then roll back application code while retaining V40 audit/state. If physical reversal is mandatory, restore the pre-upgrade backup. Never delete or rewrite Flyway history.

External production requirements are an audited media engine/SFU or equivalent infrastructure, public TURN/TLS, capacity monitoring, two real-device networks, Android MediaProjection foreground-service review, privacy text approval and current dependency/license evidence.
