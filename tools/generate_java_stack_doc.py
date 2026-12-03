from copy import deepcopy
from pathlib import Path

from docx import Document
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT
from docx.enum.text import WD_BREAK
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt


SOURCE = Path(r"C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件\HaoChat编程语言与技术栈选型说明_V1.0.docx")
OUTPUT = Path(r"C:\Users\m1839\OneDrive\桌面\ch\我的公司\即使通讯软件\HaoChat编程语言与技术栈选型说明_V1.1_Java版.docx")


def replace_paragraph(paragraph, text):
    if paragraph.runs:
        paragraph.runs[0].text = text
        for run in paragraph.runs[1:]:
            run.text = ""
    else:
        paragraph.add_run(text)


def shade_cell(cell, fill):
    tc_pr = cell._tc.get_or_add_tcPr()
    shading = tc_pr.find(qn("w:shd"))
    if shading is None:
        shading = OxmlElement("w:shd")
        tc_pr.append(shading)
    shading.set(qn("w:fill"), fill)


def set_cell_margin(cell, top=100, start=120, bottom=100, end=120):
    tc = cell._tc
    tc_pr = tc.get_or_add_tcPr()
    tc_mar = tc_pr.first_child_found_in("w:tcMar")
    if tc_mar is None:
        tc_mar = OxmlElement("w:tcMar")
        tc_pr.append(tc_mar)
    for margin_name, value in (("top", top), ("start", start), ("bottom", bottom), ("end", end)):
        node = tc_mar.find(qn(f"w:{margin_name}"))
        if node is None:
            node = OxmlElement(f"w:{margin_name}")
            tc_mar.append(node)
        node.set(qn("w:w"), str(value))
        node.set(qn("w:type"), "dxa")


def set_repeat_table_header(row):
    tr_pr = row._tr.get_or_add_trPr()
    table_header = OxmlElement("w:tblHeader")
    table_header.set(qn("w:val"), "true")
    tr_pr.append(table_header)


def style_table(table, widths):
    table.style = "Table Grid"
    table.autofit = False
    set_repeat_table_header(table.rows[0])
    for row_index, row in enumerate(table.rows):
        for column_index, cell in enumerate(row.cells):
            cell.width = widths[column_index]
            cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            set_cell_margin(cell)
            shade_cell(cell, "1F4E78" if row_index == 0 else ("EAF2F8" if row_index % 2 == 0 else "FFFFFF"))
            for paragraph in cell.paragraphs:
                paragraph.paragraph_format.space_after = Pt(0)
                paragraph.paragraph_format.line_spacing = 1.05
                for run in paragraph.runs:
                    run.font.name = "Microsoft YaHei"
                    run._element.get_or_add_rPr().rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")
                    run.font.size = Pt(8.5)
                    if row_index == 0:
                        run.bold = True
                        run.font.color.rgb = __import__("docx").shared.RGBColor(255, 255, 255)


doc = Document(SOURCE)

paragraph_replacements = {
    1: "版本 V1.1  Java 服务端方案  面向企业级即时通讯 协作平台与未来 Agent 自动化",
    2: "本说明给出 HaoChat 从首期开发到企业级交付的主技术路线。核心结论是：服务端采用 Java 21 LTS、Spring Boot 和 Maven，Web 管理端和桌面端以 TypeScript 为主，移动端以 Flutter 为主并保留原生能力桥接；数据库以 PostgreSQL 为主，Redis、对象存储和搜索服务按职责拆分。首期采用模块化单体，消息内核、音视频、文件、搜索和 Agent 通过适配层解耦，达到容量或组织条件后再拆分服务。",
    7: "少而稳定：主语言控制在 Java、TypeScript 和 Dart 三类；原生 Kotlin、Swift 仅处理平台能力。",
    14: "3.1 为什么以 Java 为主",
    15: "Java 适合企业级后台、复杂权限、审批审计、事务一致性、长期维护和私有化交付。Spring 生态能覆盖身份认证、数据访问、WebSocket、任务调度、可观测性、接口文档和安全治理，招聘、交接和运维经验也更普遍。对 HaoChat 来说，Java 能把业务 API、消息领域、文件权限、审批考勤、后台管理和 Agent 工具接入放在统一且可测试的工程体系中。",
    16: "采用 Java 不意味着第一天全面微服务化。建议使用 Spring Boot 构建模块化单体，并用 Spring Modulith 或等价的模块规则约束边界。每个模块拥有领域模型、应用服务、仓储接口、数据库迁移和公开契约，禁止跨模块直接访问内部表。WebSocket 网关、文件预览、搜索索引、推送和 RTC 回调可在容量达到阈值后独立部署。",
    33: "服务端内部优先使用 Java 接口和领域事件；拆分服务后可使用 gRPC 或 HTTP，不提前制造分布式调用。",
    54: "不建议用 Node.js 承担全部消息连接和核心业务，仅因前端团队熟悉 JavaScript 就统一全栈。",
}

for index, text in paragraph_replacements.items():
    replace_paragraph(doc.paragraphs[index], text)

stack_table = doc.tables[0]
stack_table.cell(1, 1).text = "Java 21 LTS + Spring Boot + Maven"
stack_table.cell(1, 2).text = "业务 API、WebSocket、消息领域、权限、文件、审批、考勤和后台服务"
stack_table.cell(1, 3).text = "首期模块化单体；使用模块规则约束依赖，高负载模块按指标拆分"

tool_table = doc.tables[3]
tool_table.cell(2, 0).text = "Java"
tool_table.cell(2, 1).text = "Maven Wrapper、Spotless、Checkstyle、SpotBugs、JUnit 5、Mockito、Testcontainers、JaCoCo"
tool_table.cell(2, 2).text = "编译、格式、静态检查、测试、覆盖率和依赖漏洞检查全部通过"

for table in (stack_table, tool_table):
    for row in table.rows:
        for cell in row.cells:
            for paragraph in cell.paragraphs:
                for run in paragraph.runs:
                    run.font.name = "Microsoft YaHei"
                    run._element.get_or_add_rPr().rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")

doc.add_page_break()
heading = doc.add_paragraph("十一 Java 服务端落地方案", style="Heading 1")
replace_paragraph(heading, "十一 Java 服务端落地方案")

for title, body in (
    ("11.1 基线版本", "服务端以 Java 21 LTS 为统一编译与运行基线，采用 Spring Boot 的受支持稳定版本，项目使用 Maven Wrapper 固定 Maven 版本。开发者无需依赖电脑上的全局 Maven 版本，构建机、Codex、WorkBuddy 和本地 IDEA 使用同一套命令与依赖锁定策略。"),
    ("11.2 模块与依赖", "建议按 identity、organization、messaging、group、file、workflow、attendance、rtc、notification、audit、admin、integration 划分模块。模块只能通过公开接口或领域事件协作，数据库表按模块归属，测试中加入模块依赖检查，避免后期形成无法拆分的大型工程。"),
    ("11.3 推荐框架", "核心采用 Spring Boot、Spring Security、Spring Data JDBC 或 MyBatis、Flyway、Spring WebSocket、Bean Validation、OpenAPI、Micrometer 和 OpenTelemetry。首期不强制使用完整微服务套件；服务发现、配置中心、分布式事务和网关产品只在真实部署需求出现后引入。"),
    ("11.4 测试与验收", "单元测试使用 JUnit 5 和 Mockito，数据库、Redis、对象存储等集成测试优先使用 Testcontainers。接口契约通过 OpenAPI 和契约测试固定，关键权限必须包含允许与拒绝两类用例。Codex 完成代码和开发交接单，WorkBuddy 根据同一需求 ID 独立运行测试并形成 PASS、FAIL 或 BLOCKED 报告。"),
):
    subheading = doc.add_paragraph(title, style="Heading 2")
    replace_paragraph(subheading, title)
    paragraph = doc.add_paragraph(body)
    paragraph.paragraph_format.space_after = Pt(8)

heading = doc.add_paragraph("十二 本机开发环境与安装清单", style="Heading 1")
replace_paragraph(heading, "十二 本机开发环境与安装清单")
paragraph = doc.add_paragraph("截至 2026 年 11 月 26 日，本机已具备 IDEA、Java、Maven、Git、Docker 和 Node.js。正式创建项目之前只需补齐或升级少量基础环境，不需要现在安装 Gradle、Flutter、Kubernetes、PostgreSQL 或 Redis 的本机服务。")
paragraph.paragraph_format.space_after = Pt(8)

environment_rows = [
    ("IntelliJ IDEA", "2024.1", "已安装", "可直接使用；确认已启用 Maven、Git 和 Docker 支持"),
    ("JDK", "17", "需升级", "安装 JDK 21 LTS，并在 IDEA 和 JAVA_HOME 中统一选择"),
    ("Maven", "3.6.1", "可用", "项目使用 Maven Wrapper 固定新版本，无需依赖全局 Maven"),
    ("Git", "2.38.1", "已安装", "可先使用，后续按安全维护需要升级"),
    ("Docker Desktop", "4.31.1", "已安装", "开发数据库、Redis 和对象存储优先通过容器启动"),
    ("Node.js", "18.19.1", "后续升级", "开始 Web 管理端前升级到仍受支持的 LTS 版本"),
    ("Gradle", "未配置", "不需要", "本项目统一使用 Maven"),
    ("Flutter", "未配置", "暂不需要", "开始移动端阶段时再安装并配置 Android SDK"),
]
table = doc.add_table(rows=1, cols=4)
headers = ("工具", "本机状态", "结论", "处理方式")
for index, value in enumerate(headers):
    table.rows[0].cells[index].text = value
for values in environment_rows:
    cells = table.add_row().cells
    for index, value in enumerate(values):
        cells[index].text = value
style_table(table, [Cm(3.0), Cm(3.0), Cm(2.6), Cm(9.2)])

heading = doc.add_paragraph("十三 协同运行建议", style="Heading 1")
replace_paragraph(heading, "十三 协同运行建议")
for text in (
    "首期采用指令驱动的一次性协同：用户给出明确任务、需求 ID 和完成边界，Codex 持续实现、自测并生成开发交接单；WorkBuddy 保持只读，依据交接单独立验收并生成报告。",
    "在确认 WorkBuddy 提供稳定的命令行或自动触发接口之前，不使用模拟点击或修改其内部数据库来实现无人值守。若只能通过桌面界面运行，夜间任务结束后由用户或固定的一次验收指令触发 WorkBuddy，早上查看代码、交接单和验收报告。",
    "真正的定时自动化应放在持续集成流水线中：统一执行编译、测试、安全扫描、制品构建和报告归档。Codex 与 WorkBuddy 负责开发和独立判断，流水线负责可重复执行，用户保留发布批准权。",
):
    paragraph = doc.add_paragraph(text)
    paragraph.paragraph_format.space_after = Pt(7)

heading = doc.add_paragraph("十四 版本变更", style="Heading 1")
replace_paragraph(heading, "十四 版本变更")
paragraph = doc.add_paragraph("V1.1 保留 V1.0 的总体架构、客户端、数据、Agent 和分阶段建设方向，将服务端主语言从 Go 调整为 Java，并补充 Java 工程工具链、本机环境检查和 Codex 与 WorkBuddy 的运行建议。V1.0 文件保持不变，作为上一版备份。")
paragraph.paragraph_format.space_after = Pt(8)

for paragraph in doc.paragraphs:
    for run in paragraph.runs:
        run.font.name = "Microsoft YaHei"
        run._element.get_or_add_rPr().rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")

doc.core_properties.title = "HaoChat 编程语言与技术栈选型说明 Java 服务端方案"
doc.core_properties.subject = "企业级即时通讯与未来 Agent 自动化技术栈"
doc.core_properties.comments = "V1.1 Java 服务端方案，保留 V1.0 作为上一版。"
for section in doc.sections:
    for paragraph in section.footer.paragraphs:
        if "V1.0" in paragraph.text:
            replace_paragraph(paragraph, paragraph.text.replace("V1.0", "V1.1 Java版"))
doc.save(OUTPUT)
print(OUTPUT)
