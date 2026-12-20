# ADR-0006: Tenant-isolated group meeting control plane

- Status: Accepted
- Date: 2026-12-13
- Requirement: HC-RTC-MEETING-001

## Decision

1. The RTC module owns Meeting, Participant, Command, Event and MediaSession state. Group membership is checked through the group application port; no cross-module table access is allowed.
2. Accepted commands are tenant/user idempotent and guarded by expected meeting version. Events use monotonic per-meeting sequence; REST snapshots are authoritative after gaps, expiry or offline periods.
3. Roles are HOST, CO_HOST and MEMBER. Host/co-host governance is server-authorized. Capacity counts users, not devices; a newer accepted device replaces the active device without duplicating a participant.
4. Screen sharing requires tenant policy, joined participant state, an explicit privacy acknowledgement and a separately audited platform/media adapter. The disabled adapter fails before any success command/event/state is persisted.
5. Recording is disabled by default. Policy only establishes a future authorization boundary and does not create recordings, storage or a recording claim.
6. Web exposes tenant policy and read-only metadata audit only; there is no Web meeting client.

## Failure and recovery semantics

Locked, removed, ended, capacity, role, stale-version and disabled-media failures use explicit codes. Unknown events are ignored by old clients; clients needing current state fetch the meeting REST snapshot. Screen pixels and media content never enter realtime events or audit.

## Compatibility and rollback

V40 adds new tables with tenant-composite foreign keys, constraints and disabled policies. Old clients continue messaging and one-to-one RTC. Rollback disables all meeting policies and sets `HAOCHAT_RTC_MEETING_ADAPTER=disabled`; retaining V40 tables preserves audit. Destructive reversal requires an approved backup restore.

## Consequences

Enterprise meeting governance is closed without pretending a media engine exists. Real multi-party media and screen-share E2E stay externally blocked.
