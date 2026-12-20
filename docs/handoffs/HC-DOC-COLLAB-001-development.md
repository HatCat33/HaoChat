# HC-DOC-COLLAB-001 development handoff

## Delivery identity

- Requirement: enterprise document center and secure collaboration
- Branch/base: `master`, baseline HEAD `e023a3e`; no commit or push created
- Date: 2026-12-13 Asia/Shanghai
- Developer: Codex

## Implemented scope

- V41 extends the existing secure-file aggregate with native rich-text/table versions, drafts, folders, templates, favorites, subject grants, batch results, purge confirmation and external-share authorization.
- Android-first recent/mine/group/business-space/favorites/trash/search, folder/template creation, native editing/preview, delayed draft saving, conflict/version history/restore and file lifecycle actions.
- Distinct file/document permissions, user/role/department/group/business-space grants, expiry/revocation/source explanation and no-grant-beyond-actor enforcement.
- Per-item batch authorization/transactions with partial results; classification, watermark, download/open-with restrictions; legal hold/retention and two-step purge.
- Supplier-neutral external Office port defaults disabled. Native formats work independently. Web provides only policy/lifecycle/audit management.
- Complete OpenAPI paths, ADR-0007 and official-source/configuration/migration/rollback guide.

## Permissions, isolation and audit

Every action is authorized by the server and tenant-bound. Drafts are private per user; versions are immutable. Purge tokens bind actor/tenant/file/version and expire. External sharing creates an authorization record only and never silently delivers content. Audit excludes document body and credentials.

## Verification

- `DocumentCollaborationFlowTest`: 4 tests passed; `SecureFileApiTest`: 3 tests passed in the Java 21 focused gate. Covered conflict, immutable versions, restore, grant expiry/revoke, cross-tenant invisibility, batch partial success, legal hold, purge, ownership, external sharing and Office fail closed.
- Final Java 21 `mvnw.cmd -B verify`: 159 tests, 0 failures/errors/skips, `BUILD SUCCESS`.
- Final Android compile/unit results are app 250 tests and core-sync 11 tests, all 0 failures/errors/skips. The combined gate found one optional-camera manifest lint error outside document behavior; it was fixed and the focused lint rerun passed without a baseline or suppression.
- Evidence: `round23-core-tests-5.log`, `android-document-focused-2.log`, `round23-management-focused-jdk21.log`, `final-maven-verify.log`, `final-android-gates.log` and `android-lint-fix01.log`.

## Migration and rollback

See `docs/DOCUMENT_COLLABORATION_CONFIGURATION_AND_ROLLBACK.md`. Disable external sharing/Office before application rollback and preserve database/object-store consistency. Never rewrite V41/Flyway history.

## Known risk / acceptance focus

- `BLOCKED_EXTERNAL_OFFICE_INTEGRATION`: requires a selected ONLYOFFICE/Collabora-pattern service, exact license/CVE review, trusted TLS, endpoint, callback secret/verification, tenant routing and production monitoring.
- `BLOCKED_EXTERNAL_PLAN_SYNC_PERMISSION`: the user made the requirements directory read-only, so the external project-plan copy cannot be synchronized in this run.
