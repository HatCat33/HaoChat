# HC-RTC-MEDIA-002 development handoff

## Delivery identity

- Requirement: one-to-one real-media readiness
- Branch/base: `master`, baseline HEAD `e023a3e`; no commit or push created
- Date: 2026-12-13 Asia/Shanghai
- Developer: Codex

## Implemented scope

- V39 audio/video policy, media kind compatibility, bounded quality/failure telemetry and indexes.
- Supplier-neutral server `RtcMediaAdapter` and Android `RtcMediaEngine`; disabled defaults fail closed without fake connected state.
- Android camera/microphone intent, camera switch, mute, earpiece/speaker/Bluetooth route, audio focus, lifecycle/network reconnect and weak-network audio-first presentation/control.
- Tenant-admin audio/video/telemetry/degradation/capacity policy and content-free call/quality audit; Web remains management only.
- OpenAPI, realtime compatibility, ADR-0005, configuration and migration/rollback documentation.

## Explicitly not implemented

- No WebRTC binary was added. No audible/visible two-device E2E claim is made.
- No deployment, publish, APK/AAB packaging or device installation was performed.

## Permissions, isolation and audit

Server checks identity, tenant, call participant, trusted device, media kind and tenant policy. Quality samples are participant-scoped and admin audit is tenant-scoped. Samples exclude media, SDP/ICE, tokens and complete IP data. Policy changes and quality failures are auditable.

## Verification

- Final Java 21 `mvnw.cmd -B verify`: 159 tests, 0 failures/errors/skips, `BUILD SUCCESS`; V1-to-V41 migrations and architecture checks are included.
- Final Android compile/unit gate completed with app 250 tests and core-sync 11 tests, all 0 failures/errors/skips. The first lint gate exposed a missing optional-camera feature declaration; the manifest was corrected and `:app:lintDebug` then passed without lowering the lint gate.
- V1-to-V41 migration also ran successfully in focused integration testing; migration continuity is exactly V1 through V41 with no gaps or duplicates.
- Evidence directory: `F:\HaoChat-LocalData\iterations\2026-12-13-three-rounds`.

## Migration and rollback

See `docs/RTC_MEDIA_MIGRATION_AND_ROLLBACK.md` and `docs/RTC_CONFIGURATION_GUIDE.md`. Disable tenant video/telemetry and set the adapter to `disabled` before application rollback; preserve migration history.

## Known risk / acceptance focus

- `BLOCKED_EXTERNAL_RTC_MEDIA_E2E`: requires an audited media engine, public TURN/TLS, two real devices on independent networks, Bluetooth/OEM lifecycle and weak-network evidence.
- `BLOCKED_FRESH_NVD_UPDATE`: no new media binary was introduced, but production selection still needs current SBOM/license/CVE review.
