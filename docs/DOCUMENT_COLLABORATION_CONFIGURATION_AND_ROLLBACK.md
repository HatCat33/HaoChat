# HC-DOC-COLLAB-001 configuration, official sources and rollback

## Safe defaults

- `HAOCHAT_DOCUMENT_OFFICE_ADAPTER=disabled`
- `HAOCHAT_DOCUMENT_OFFICE_ENDPOINT=`
- `HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET=`

Empty or disabled configuration returns `DOCUMENT_OFFICE_UNAVAILABLE`; it never generates a fake editor URL. Secrets belong in the deployment secret manager, not Git, database audit metadata or logs.

## Supported adapter patterns

The port is compatible with a short-lived session pattern used by ONLYOFFICE Docs and Collabora Online/WOPI integrations: authenticated user identity, document/version reference, allowed actions, expiring editor URL, signed callback reference, timeout and explicit failure. The repository contains no vendor binary or production adapter.

Official project locations:

- ONLYOFFICE Docs developer documentation: `https://api.onlyoffice.com/docs/docs-api/`
- ONLYOFFICE Docs source and license: `https://github.com/ONLYOFFICE/DocumentServer`
- Collabora Online SDK/WOPI documentation: `https://sdk.collaboraonline.com/`
- Collabora Online source: `https://github.com/CollaboraOnline/online`

Before selection, legal/security teams must review the exact edition, license, image digest, SBOM/CVEs, update policy and data-processing terms. Local evaluation may use isolated test TLS and synthetic documents. Production requires trusted TLS, callback allow-listing/signatures, tenant routing, egress controls, backup/monitoring and no public editor URLs.

## Migration and rollback

V41 is additive after V40 and extends existing secure-file tables. Back up PostgreSQL and file storage together, test V40-to-V41, verify default external sharing/Office are disabled, and validate native content size/permission constraints. Rollback disables external sharing and Office, sets the adapter to `disabled`, and rolls the application back while preserving V41 data. Physical reversal requires synchronized database/object-store backup restore; never edit Flyway history.

`HC-DOC-COLLAB-001-FIX01` has no migration or configuration change. It corrects authorized center queries, MOVE target preflight, batch DOWNLOAD/GRANT behavior, contracts, and Android folder/template/search wiring. Rolling the application back before FIX01 leaves V41 data intact but reintroduces the documented center 500, MOVE 500, missing batch operations, and incomplete Android entry points; use only as an emergency rollback while the original WorkBuddy FAIL remains open.

## HC-EVE-20261220-CONNECT · Android 原生表格

在“文档”中打开 HaoChat 表格。横向工具栏的“逐行查看”从屏幕上方可见行开始，行号菜单也可进入。只读时点击行号。先查找再点“逐行查看结果”，上下行只在当前命中结果间移动，标题保留原行号。输入列名或内容筛选字段，点字段返回原表对应位置并退出查找。

在可编辑表格中，列菜单的“按此列排序”预填当前列。文本按字符编码区分大小写，数字使用普通十进制、最多 128 个字符，忽略首尾空白，同值保持顺序，两种方向均将空值移到末尾。排序移动整行且不改表头。

“批量粘贴”需要主动在输入框内粘贴纯文本。起始行、列从 1 开始。按制表符和换行分隔，保留空格与空字段，忽略末尾一个行终止符。空字段会清除该格内容。没有 CSV 引号规则，不支持带内部换行或制表符的单元格。最多 65536 字符，必须为矩形且完全位于现有表格之内。公式仅作文本。单元格最多 10000 字符，序列化正文最多 2 MiB。

先检查预览的数量和样例，确认后沿用原编辑器自动草稿，撤销或重做各一次作用于整批，正式保存仍需单独操作。切换文档、失权、冲突或版本变更后重新核对，不能沿用旧预览。无新增存储和 SQL。回滚前先核对云端与本机草稿，旧版可读相同的原生内容，已发布内容按权限恢复为新版本。
