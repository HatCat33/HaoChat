# ADR-0007: Enterprise document collaboration on the secure file boundary

- Status: Accepted
- Date: 2026-12-13
- Requirement: HC-DOC-COLLAB-001

## Decision

1. Documents extend the existing file aggregate and object/version lifecycle. They do not create a second object store or bypass `SecureFileAccess`.
2. Native `HAOCHAT_RICH_TEXT` and `HAOCHAT_TABLE` content is bounded structured JSON stored in immutable file versions. Drafts are private per user; every save uses a base version and idempotency key. Restore creates a new version.
3. Metadata, preview, download, content edit, version create/read/restore, rename, move, copy, internal forward, external share, soft delete, restore, purge, permission management, ownership transfer and audit read remain distinct permissions with default deny.
4. Grants resolve users through public organization/group ports, include subject/source/expiry/revocation, and cannot exceed the actor's current rights. Batch operations authorize and transact each item independently.
5. Purge requires a deleted document, PURGE permission, no legal hold/active retention, an impact preview, a short-lived actor/file/version-bound token and explicit confirmation. Audit survives file purge.
6. External Office is a supplier-neutral port compatible with ONLYOFFICE/Collabora session patterns. It is disabled by default and requires deployment TLS, callback authentication, pinned versions and license/CVE review. Native formats do not depend on it.
7. Web is policy/lifecycle/audit management only. Android is the native editing client.

## Compatibility and rollback

V41 expands existing file tables and permissions using safe defaults and additive tables. Existing binary-file clients continue using `/files`. Rollback disables external sharing/Office, preserves native versions as immutable data and rolls the application back; schema removal requires backup restore and must not edit V1-V41 history.

## Consequences

Native enterprise collaboration remains usable without an external Office suite. High-fidelity proprietary formats remain an explicit external integration blocker.
