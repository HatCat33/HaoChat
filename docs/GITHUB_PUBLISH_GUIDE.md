# HaoChat GitHub 私有仓库发布说明

## 一 当前安排

本次发布任务为 `HC-REPO-001`。在用户审阅并修改文档前，不创建远程仓库、不提交本批变更、不推送 GitHub。用户确认后，由 Codex 或项目所有者运行受控脚本完成发布。

目标仓库：`HatCat33/HaoChat`，可见性固定为 `PRIVATE`，默认分支为 `master`。脚本不会创建公开仓库，不会强制推送，也不会创建生产发行版。

## 二 本次准备上传的内容

远程仓库将包含当前 Git 基线已经跟踪的全部 265 个项目文件，以及本批审阅后新增或更新的内容。

### 本批新增文档

| 文件 | 用途 |
|---|---|
| `SECURITY.md` | 安全问题报告、密钥处理和生产前要求 |
| `docs/acceptance/HC-REPO-001.md` | 本次私有仓库发布的验收条件 |
| `docs/handoffs/HC-REPO-001-development.md` | 本次实现、验证和回滚交接 |
| `docs/GITHUB_PUBLISH_GUIDE.md` | 上传范围、脚本、复核和回滚说明 |
| `docs/reports/HC-HARDEN-001-ACCEPTANCE-2026-12-04.md` | WorkBuddy 初次 PASS 原始报告 |
| `docs/reports/HC-HARDEN-001-REVERIFY-2026-12-04.md` | WorkBuddy 补充重验原始报告；依赖 CVE 审计仍 BLOCKED |
| `tools/repository/Publish-HaoChatToGitHub.ps1` | 私有仓库创建、提交、推送和结果核验脚本 |

### 本批更新文档

| 文件 | 主要变化 |
|---|---|
| `README.md` | 中文项目说明、能力、架构、启动、配置、质量检查、迁移、限制和仓库策略 |
| `docs/PROJECT_PLAN_M1.md` | 同步 EP-11、加固验收、NVD 阻塞和仓库归档状态 |
| `docs/SESSION_HANDOFF.md` | 更新准确 Git、WorkBuddy、NVD 和下一步状态 |
| `HaoChat项目计划_M1.md`（需求资料目录） | 与仓库执行版同步；该外部文件本身不上传，只用于保持用户查看版一致 |

### 已有仓库内容

已有基线包括 Java 服务端、Web 内测页面、Flyway 迁移、自动化测试、OpenAPI、开发和验收资料、Maven Wrapper、Docker Compose 和审核工具。上传不是生产部署，也不会启动公网服务。

## 三 明确不会上传的内容

- `.env` 和任何真实密码、访问令牌、刷新令牌、私钥或 NVD API Key；
- `target/`、测试报告、构建产物、审核账号和运行日志；
- `.tools/` 中的本机 JDK 和工具缓存；
- `__pycache__/`、`*.pyc` 等 Python 本地缓存；
- `.idea/`、`.vscode/` 和其他编辑器状态；
- JVM 崩溃日志、堆转储、`hs_err_pid*`、`replay_pid*`；
- PostgreSQL/Redis 本地数据卷、生产数据或个人隐私数据；
- 需求资料目录中的原始工作簿、图片和用户查看版计划文件。

## 四 审阅重点

运行上传前请重点检查：

1. `README.md` 对产品能力和限制的表述是否符合预期。
2. `SECURITY.md` 的私有报告方式和禁止事项是否合适。
3. `docs/PROJECT_PLAN_M1.md` 的当前状态是否准确。
4. 两份 `HC-HARDEN-001` 报告是否保持 WorkBuddy 原始内容和结论。
5. 仓库名称 `HatCat33/HaoChat` 和私有可见性是否符合预期。

用户可以直接修改上述文档。修改完成后应重新运行全量测试、计划哈希和禁入文件检查，再上传。

可以先运行只读预检。该模式不会暂存、提交、创建仓库或上传：

```powershell
.\tools\repository\Publish-HaoChatToGitHub.ps1 -ValidateOnly
```

## 五 运行上传脚本

在 `F:\HaoChat` 打开 PowerShell：

```powershell
.\tools\repository\Publish-HaoChatToGitHub.ps1 -ConfirmPublish
```

脚本会依次：

1. 确认 GitHub CLI 已登录、当前分支为 `master`；
2. 检查禁入文件和 `.gitignore` 保护；
3. 核对两份项目计划 SHA-256 一致；
4. 暂存全部已审阅变更并再次检查禁入文件；
5. 创建本批 Git 提交；
6. 创建或核对 `HatCat33/HaoChat` 私有仓库；
7. 通过普通 push 上传 `master`，不使用强推；
8. 核对远程可见性和本地/远程提交哈希一致。

可自定义提交信息，但仓库可见性不能改为公开：

```powershell
.\tools\repository\Publish-HaoChatToGitHub.ps1 `
  -CommitMessage 'docs: archive HaoChat enterprise web baseline' `
  -ConfirmPublish
```

## 六 发布后复核与回滚

发布后应复核：

```powershell
gh repo view HatCat33/HaoChat --json nameWithOwner,visibility,url,defaultBranchRef
git status --short --branch
git log -2 --oneline --decorate
```

若文档需要更正，新增修订提交并再次普通推送，不改写已经共享的历史。若整批内容需要撤回，优先使用 `git revert <本次提交>` 形成可审计回滚；删除远程仓库属于破坏性操作，脚本不会执行，必须由项目所有者另行明确批准。