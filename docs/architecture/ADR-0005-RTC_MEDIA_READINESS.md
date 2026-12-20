# ADR-0005: Supplier-neutral one-to-one media readiness

- Status: Accepted
- Date: 2026-12-13
- Requirement: HC-RTC-MEDIA-002
- Extends: ADR-0003 and ADR-0004

## Decision

1. `RtcMediaAdapter` and Android `RtcMediaEngine` remain supplier-neutral ports. The default adapter/engine is `disabled` and returns an explicit unavailable result; it never advances a call to connected media.
2. Call media kind is `AUDIO` or `VIDEO`; old clients that omit it retain `AUDIO`. Camera, microphone, audio route, lifecycle, network change and quality sampling are local intents that never grant server permissions.
3. Tenant policy independently controls audio, video, quality telemetry, audio-first degradation and video capacity. Server authorization and trusted-device checks remain authoritative.
4. Quality telemetry contains bounded numeric and enum fields only. SDP, ICE payloads, media content, full IP addresses, tokens and address-book data are forbidden from telemetry, audit and logs.
5. Weak network disables video before audio when policy allows. Recovery restores video only when policy, user intent and engine availability still permit it.
6. Web remains policy/audit only and must not instantiate browser media APIs.

## Dependency and security review

No RTC media binary or new Maven/Gradle dependency is added by this decision. Therefore no supplier license is accepted by implication. A production engine requires pinned versions, license review, current CVE/SBOM review, rollback testing and an approved adapter implementation. Fresh NVD evidence is currently blocked and is recorded separately.

## Compatibility and rollback

V39 only expands RTC policy/call metadata and adds bounded quality samples. Defaults are safe for old tenants and old clients. Rollback first disables video/telemetry and returns the environment adapter to `disabled`; application rollback may retain V39 data. Physical schema reversal requires backup restore, never Flyway history edits.

## Consequences

The control plane, Android UI and failure behavior are independently testable. Audible/visible E2E remains blocked until an audited engine, public TURN/TLS and two real devices on separate networks are available.
