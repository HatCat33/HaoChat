package com.haochat.approval.infrastructure;



import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import com.haochat.approval.ApprovalService;
import com.haochat.approval.ApprovalService.*;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.haochat.identity.AuthPrincipal;
import com.haochat.approval.api.ApprovalStatusChanged;
import com.haochat.approval.api.ApprovalWorkflowGateway;
import com.haochat.file.api.SecureFileAccess;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.notification.api.NotificationPublisher;
import com.haochat.shared.audit.AuditLogPort;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JdbcApprovalService extends ApprovalService implements ApprovalWorkflowGateway  {

    private static final TypeReference<List<FormField>> FORM_FIELDS = new TypeReference<>() { };
    private static final TypeReference<FlowSchema> FLOW_SCHEMA = new TypeReference<>() { };
    private static final TypeReference<Map<String, Object>> FORM_DATA = new TypeReference<>() { };

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final NotificationPublisher notificationPublisher;
    private final SecureFileAccess secureFileAccess;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogPort auditLog;

    private static final Map<String, Template> BUILT_IN_TEMPLATES = builtInTemplates();

    public JdbcApprovalService(JdbcTemplate jdbc, ObjectMapper objectMapper, NotificationPublisher notificationPublisher,
            SecureFileAccess secureFileAccess, ApplicationEventPublisher eventPublisher, AuditLogPort auditLog) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.notificationPublisher = notificationPublisher;
        this.secureFileAccess = secureFileAccess;
        this.eventPublisher = eventPublisher;
        this.auditLog = auditLog;
    }

    @Autowired
    public JdbcApprovalService(ApprovalPersistence persistence, ObjectMapper objectMapper,
            NotificationPublisher notificationPublisher, SecureFileAccess secureFileAccess,
            ApplicationEventPublisher eventPublisher, AuditLogPort auditLog) {
        this(persistence.jdbc(), objectMapper, notificationPublisher, secureFileAccess, eventPublisher, auditLog);
    }

    public List<TemplateSummary> templates(AuthPrincipal actor) {
        return BUILT_IN_TEMPLATES.values().stream()
                .map(template -> new TemplateSummary(template.code(), template.name(), template.description(),
                        template.fields().size()))
                .toList();
    }

    @Transactional
    public Definition copyTemplate(AuthPrincipal actor, String templateCode, String requestId) {
        requireAdmin(actor);
        String code = templateCode == null ? "" : templateCode.trim().toUpperCase();
        Template template = BUILT_IN_TEMPLATES.get(code);
        if (template == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "内置审批模板不存在");
        List<UUID> defaultApprovers = jdbc.queryForList("""
                SELECT id FROM identity_user_projection WHERE tenant_id = ? AND status = 'ACTIVE' AND role = 'TENANT_ADMIN'
                ORDER BY created_at, id LIMIT 1
                """, UUID.class, actor.tenantId());
        if (defaultApprovers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "企业没有可用管理员作为默认审批人");
        }
        DefinitionDraft draft = new DefinitionDraft(template.name(), template.description(), template.fields(),
                List.of(new FlowStep("管理员审批", "SINGLE", defaultApprovers, null)), List.of());
        Definition copied = createDefinition(actor, draft, requestId);
        jdbc.update("UPDATE approval_definitions SET template_code = ? WHERE id = ? AND tenant_id = ?",
                template.code(), copied.id(), actor.tenantId());
        audit(actor, "APPROVAL_TEMPLATE_COPIED", "APPROVAL_DEFINITION", copied.id(), requestId);
        return copied;
    }

    private static Map<String, Template> builtInTemplates() {
        Map<String, Template> templates = new LinkedHashMap<>();
        templates.put("LEAVE", new Template("LEAVE", "请假申请", "请假时间、类型与事由，可复制后调整规则和审批人", List.of(
                field("leaveType", "请假类型", "SELECT", true, "年假", "事假", "病假", "其他"),
                field("startDate", "开始日期", "DATE", true), field("endDate", "结束日期", "DATE", true),
                field("duration", "请假时长（天）", "NUMBER", true), field("reason", "请假事由", "TEXT", true))));
        templates.put("CLOCK_CORRECTION", new Template("CLOCK_CORRECTION", "补卡申请", "缺卡日期、班次、原因与说明", List.of(
                field("clockDate", "补卡日期", "DATE", true), field("shift", "班次", "TEXT", true),
                field("clockType", "补卡类型", "SELECT", true, "上班卡", "下班卡"),
                field("reason", "补卡原因", "TEXT", true))));
        templates.put("TRAVEL", new Template("TRAVEL", "出差申请", "出差日期、目的地和事由", List.of(
                field("startDate", "开始日期", "DATE", true), field("endDate", "结束日期", "DATE", true),
                field("destination", "目的地", "TEXT", true), field("reason", "出差事由", "TEXT", true))));
        templates.put("OVERTIME", new Template("OVERTIME", "加班申请", "加班日期、时长和事由", List.of(
                field("overtimeDate", "加班日期", "DATE", true), field("hours", "加班时长（小时）", "NUMBER", true),
                field("reason", "加班事由", "TEXT", true))));
        templates.put("FILE_EXTERNAL", new Template("FILE_EXTERNAL", "文件外发申请", "外发对象、有效期、用途和文件标识；真实附件授权仍由文件模块独立校验", List.of(
                field("fileId", "文件标识", "TEXT", true), field("recipient", "外发对象", "TEXT", true),
                field("expiresOn", "失效日期", "DATE", true), field("reason", "外发用途", "TEXT", true))));
        return java.util.Collections.unmodifiableMap(templates);
    }

    private static FormField field(String key, String label, String type, boolean required, String... options) {
        return new FormField(key, label, type, required, List.of(options));
    }

    @Transactional
    public Definition createDefinition(AuthPrincipal actor, DefinitionDraft draft, String requestId) {
        requireAdmin(actor);
        ValidatedDraft valid = validateDraft(actor, draft);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO approval_definitions
                    (id, tenant_id, name, description, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, 'DRAFT', ?, ?)
                """, id, actor.tenantId(), valid.name(), valid.description(), actor.userId(), actor.userId());
        saveDraft(actor, id, valid);
        audit(actor, "APPROVAL_DEFINITION_CREATED", "APPROVAL_DEFINITION", id, requestId);
        return definition(actor, id, true);
    }

    @Transactional
    public Definition updateDraft(AuthPrincipal actor, UUID definitionId, DefinitionDraft draft, String requestId) {
        requireAdmin(actor);
        requireDefinition(actor, definitionId, true);
        ValidatedDraft valid = validateDraft(actor, draft);
        jdbc.update("""
                UPDATE approval_definitions
                SET name = ?, description = ?, updated_by = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND tenant_id = ?
                """, valid.name(), valid.description(), actor.userId(), definitionId, actor.tenantId());
        saveDraft(actor, definitionId, valid);
        audit(actor, "APPROVAL_DEFINITION_DRAFT_UPDATED", "APPROVAL_DEFINITION", definitionId, requestId);
        return definition(actor, definitionId, true);
    }

    @Transactional
    public Definition publish(AuthPrincipal actor, UUID definitionId, String confirmation, String requestId) {
        requireAdmin(actor);
        if (!"PUBLISH_APPROVAL_DEFINITION".equals(confirmation)) {
            throw badRequest("确认词必须为 PUBLISH_APPROVAL_DEFINITION");
        }
        Map<String, Object> row = requireDefinition(actor, definitionId, true);
        List<Map<String, Object>> drafts = jdbc.queryForList("""
                SELECT form_schema_json, flow_schema_json FROM approval_drafts
                WHERE definition_id = ? AND tenant_id = ?
                """, definitionId, actor.tenantId());
        if (drafts.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "审批定义没有可发布的草稿");
        }
        int version = ((Number) row.get("current_version")).intValue() + 1;
        Map<String, Object> draft = drafts.getFirst();
        jdbc.update("""
                INSERT INTO approval_definition_versions
                    (id, tenant_id, definition_id, version_no, name, description, form_schema_json,
                     flow_schema_json, published_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), actor.tenantId(), definitionId, version, row.get("name"),
                row.get("description"), draft.get("form_schema_json"), draft.get("flow_schema_json"), actor.userId());
        jdbc.update("""
                UPDATE approval_definitions SET status = 'PUBLISHED', current_version = ?, updated_by = ?,
                    updated_at = CURRENT_TIMESTAMP WHERE id = ? AND tenant_id = ?
                """, version, actor.userId(), definitionId, actor.tenantId());
        audit(actor, "APPROVAL_DEFINITION_PUBLISHED", "APPROVAL_DEFINITION", definitionId, requestId);
        return definition(actor, definitionId, true);
    }

    @Transactional
    public Definition disable(AuthPrincipal actor, UUID definitionId, String confirmation, String requestId) {
        requireAdmin(actor);
        if (!"DISABLE_APPROVAL_DEFINITION".equals(confirmation)) {
            throw badRequest("确认词必须为 DISABLE_APPROVAL_DEFINITION");
        }
        int changed = jdbc.update("""
                UPDATE approval_definitions SET status = 'DISABLED', updated_by = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND tenant_id = ? AND status = 'PUBLISHED'
                """, actor.userId(), definitionId, actor.tenantId());
        if (changed == 0) {
            requireDefinition(actor, definitionId, true);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "只有已发布审批定义可以停用");
        }
        audit(actor, "APPROVAL_DEFINITION_DISABLED", "APPROVAL_DEFINITION", definitionId, requestId);
        return definition(actor, definitionId, true);
    }

    public List<DefinitionSummary> definitions(AuthPrincipal actor) {
        boolean admin = actor.isTenantAdmin();
        return jdbc.query("""
                SELECT id, name, description, status, current_version, template_code, updated_at
                FROM approval_definitions
                WHERE tenant_id = ? AND (? OR status = 'PUBLISHED')
                ORDER BY updated_at DESC, id
                """, (rs, row) -> new DefinitionSummary(rs.getObject("id", UUID.class), rs.getString("name"),
                rs.getString("description"), rs.getString("status"), rs.getInt("current_version"),
                rs.getString("template_code"), rs.getTimestamp("updated_at").toInstant()), actor.tenantId(), admin);
    }

    public Definition definition(AuthPrincipal actor, UUID definitionId, boolean preferDraft) {
        Map<String, Object> row = requireDefinition(actor, definitionId, actor.isTenantAdmin());
        boolean canUseDraft = preferDraft && actor.isTenantAdmin();
        List<Map<String, Object>> schemas = canUseDraft ? jdbc.queryForList("""
                SELECT form_schema_json, flow_schema_json, NULL::integer version_no
                FROM approval_drafts WHERE tenant_id = ? AND definition_id = ?
                """, actor.tenantId(), definitionId) : List.of();
        if (schemas.isEmpty()) {
            schemas = jdbc.queryForList("""
                    SELECT form_schema_json, flow_schema_json, version_no
                    FROM approval_definition_versions
                    WHERE tenant_id = ? AND definition_id = ?
                    ORDER BY version_no DESC LIMIT 1
                    """, actor.tenantId(), definitionId);
        }
        List<FormField> fields = List.of();
        FlowSchema flow = new FlowSchema(List.of(), List.of());
        Integer version = null;
        if (!schemas.isEmpty()) {
            fields = read((String) schemas.getFirst().get("form_schema_json"), FORM_FIELDS);
            flow = read((String) schemas.getFirst().get("flow_schema_json"), FLOW_SCHEMA);
            version = schemas.getFirst().get("version_no") == null ? null
                    : ((Number) schemas.getFirst().get("version_no")).intValue();
        }
        return new Definition((UUID) row.get("id"), (String) row.get("name"), (String) row.get("description"),
                (String) row.get("status"), ((Number) row.get("current_version")).intValue(), version, fields,
                flow.steps(), flow.watcherUserIds());
    }

    @Transactional
    public Instance submit(AuthPrincipal actor, UUID definitionId, String title, Map<String, Object> formData,
            String requestId) {
        return submit(actor, definitionId, title, formData, List.of(), requestId);
    }

    @Transactional
    public Instance submit(AuthPrincipal actor, UUID definitionId, String title, Map<String, Object> formData,
            List<UUID> requestedFileIds, String requestId) {
        Map<String, Object> definition = requireDefinition(actor, definitionId, false);
        if (!"PUBLISHED".equals(definition.get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "审批定义未发布或已停用");
        }
        List<Map<String, Object>> versions = jdbc.queryForList("""
                SELECT id, version_no, form_schema_json, flow_schema_json
                FROM approval_definition_versions WHERE tenant_id = ? AND definition_id = ?
                    AND version_no = ?
                """, actor.tenantId(), definitionId, definition.get("current_version"));
        if (versions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "审批定义发布版本不存在");
        }
        Map<String, Object> version = versions.getFirst();
        List<FormField> fields = read((String) version.get("form_schema_json"), FORM_FIELDS);
        Map<String, Object> cleanData = validateFormData(fields, formData);
        FlowSchema flow = read((String) version.get("flow_schema_json"), FLOW_SCHEMA);
        UUID instanceId = UUID.randomUUID();
        String cleanTitle = required(title, "审批标题", 200);
        List<UUID> fileIds = requestedFileIds == null ? List.of()
                : new ArrayList<>(new LinkedHashSet<>(requestedFileIds));
        if (fileIds.size() > 10) throw badRequest("审批附件不能超过 10 个");
        for (UUID fileId : fileIds) secureFileAccess.require(actor, fileId, Permission.PREVIEW);
        jdbc.update("""
                INSERT INTO approval_instances
                    (id, tenant_id, definition_id, definition_version_id, applicant_user_id, title, form_data_json)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, instanceId, actor.tenantId(), definitionId, version.get("id"), actor.userId(), cleanTitle,
                json(cleanData));
        for (UUID watcher : new LinkedHashSet<>(flow.watcherUserIds())) {
            jdbc.update("INSERT INTO approval_watchers (tenant_id, instance_id, user_id) VALUES (?, ?, ?)",
                    actor.tenantId(), instanceId, watcher);
        }
        for (UUID fileId : fileIds) {
            jdbc.update("""
                    INSERT INTO approval_attachments (tenant_id, instance_id, file_id, attached_by)
                    VALUES (?, ?, ?, ?)
                    """, actor.tenantId(), instanceId, fileId, actor.userId());
        }
        trace(actor, instanceId, "SUBMITTED", "已提交", null, 0, null, "PENDING", requestId);
        moveToNextStep(actor, instanceId, flow, cleanData, -1, requestId);
        grantAttachments(actor, instanceId, currentPendingAssignees(actor, instanceId), requestId);
        audit(actor, "APPROVAL_INSTANCE_SUBMITTED", "APPROVAL_INSTANCE", instanceId, requestId);
        return instance(actor, instanceId);
    }

    @Override
    @Transactional
    public UUID submit(AuthPrincipal actor, UUID definitionId, String requiredTemplateCode, String title,
            Map<String, Object> formData, String requestId) {
        List<String> codes = jdbc.queryForList("SELECT template_code FROM approval_definitions "
                + "WHERE id = ? AND tenant_id = ? AND status = 'PUBLISHED'", String.class,
                definitionId, actor.tenantId());
        if (codes.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "审批定义不存在");
        if (requiredTemplateCode == null || !requiredTemplateCode.equals(codes.getFirst())) {
            throw badRequest("审批定义模板类型不匹配");
        }
        return submit(actor, definitionId, title, formData, requestId).id();
    }

    public List<InstanceSummary> instances(AuthPrincipal actor, String view) {
        String cleanView = view == null ? "MINE" : view.trim().toUpperCase();
        String predicate = switch (cleanView) {
            case "MINE" -> "i.applicant_user_id = ?";
            case "TASKS" -> "EXISTS (SELECT 1 FROM approval_tasks t WHERE t.tenant_id = i.tenant_id "
                    + "AND t.instance_id = i.id AND t.assignee_user_id = ? AND t.status = 'PENDING')";
            case "WATCHING" -> "EXISTS (SELECT 1 FROM approval_watchers w WHERE w.tenant_id = i.tenant_id "
                    + "AND w.instance_id = i.id AND w.user_id = ?)";
            default -> throw badRequest("view 只能是 MINE、TASKS 或 WATCHING");
        };
        return jdbc.query("""
                SELECT i.id, i.title, i.status, i.current_step, i.submitted_at, v.name definition_name,
                       u.display_name applicant_name
                FROM approval_instances i
                JOIN approval_definitions d ON d.id = i.definition_id AND d.tenant_id = i.tenant_id
                JOIN approval_definition_versions v ON v.id = i.definition_version_id AND v.tenant_id = i.tenant_id
                JOIN identity_user_projection u ON u.id = i.applicant_user_id AND u.tenant_id = i.tenant_id
                WHERE i.tenant_id = ? AND (""" + predicate + ") ORDER BY i.submitted_at DESC, i.id",
                (rs, row) -> new InstanceSummary(rs.getObject("id", UUID.class), rs.getString("title"),
                        rs.getString("definition_name"), rs.getString("applicant_name"), rs.getString("status"),
                        rs.getInt("current_step"), rs.getTimestamp("submitted_at").toInstant()),
                actor.tenantId(), actor.userId());
    }

    public List<Task> tasks(AuthPrincipal actor) {
        return jdbc.query("""
                SELECT t.id, t.instance_id, i.title, t.step_index, t.step_name, t.mode, t.status, t.created_at,
                       u.display_name applicant_name
                FROM approval_tasks t
                JOIN approval_instances i ON i.id = t.instance_id AND i.tenant_id = t.tenant_id
                JOIN identity_user_projection u ON u.id = i.applicant_user_id AND u.tenant_id = i.tenant_id
                WHERE t.tenant_id = ? AND t.assignee_user_id = ? AND t.status = 'PENDING'
                ORDER BY t.created_at, t.id
                """, (rs, row) -> new Task(rs.getObject("id", UUID.class),
                rs.getObject("instance_id", UUID.class), rs.getString("title"), rs.getString("applicant_name"),
                rs.getInt("step_index"), rs.getString("step_name"), rs.getString("mode"), rs.getString("status"),
                rs.getTimestamp("created_at").toInstant()), actor.tenantId(), actor.userId());
    }

    public Instance instance(AuthPrincipal actor, UUID instanceId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT i.*, v.name definition_name, v.version_no, u.display_name applicant_name,
                       v.form_schema_json, v.flow_schema_json
                FROM approval_instances i
                JOIN approval_definitions d ON d.id = i.definition_id AND d.tenant_id = i.tenant_id
                JOIN approval_definition_versions v ON v.id = i.definition_version_id AND v.tenant_id = i.tenant_id
                JOIN identity_user_projection u ON u.id = i.applicant_user_id AND u.tenant_id = i.tenant_id
                WHERE i.id = ? AND i.tenant_id = ? AND (
                    i.applicant_user_id = ?
                    OR EXISTS (SELECT 1 FROM approval_tasks t WHERE t.tenant_id = i.tenant_id
                        AND t.instance_id = i.id AND t.assignee_user_id = ?)
                    OR EXISTS (SELECT 1 FROM approval_watchers w WHERE w.tenant_id = i.tenant_id
                        AND w.instance_id = i.id AND w.user_id = ?)
                    OR EXISTS (SELECT 1 FROM approval_task_transfers x WHERE x.tenant_id = i.tenant_id
                        AND x.instance_id = i.id AND (x.from_user_id = ? OR x.to_user_id = ?))
                    OR EXISTS (SELECT 1 FROM approval_task_countersigns c WHERE c.tenant_id = i.tenant_id
                        AND c.instance_id = i.id AND c.added_user_id = ?)
                )
                """, instanceId, actor.tenantId(), actor.userId(), actor.userId(), actor.userId(), actor.userId(),
                actor.userId(), actor.userId());
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "审批实例不存在");
        }
        Map<String, Object> row = rows.getFirst();
        List<TaskDetail> taskDetails = jdbc.query("""
                SELECT t.id, t.step_index, t.step_name, t.mode, t.round_no, t.status, t.decision, t.opinion,
                       t.assignee_user_id, u.display_name assignee_name, t.created_at, t.decided_at
                FROM approval_tasks t JOIN identity_user_projection u ON u.id = t.assignee_user_id AND u.tenant_id = t.tenant_id
                WHERE t.tenant_id = ? AND t.instance_id = ? ORDER BY t.step_index, t.created_at, t.id
                """, (rs, number) -> new TaskDetail(rs.getObject("id", UUID.class), rs.getInt("step_index"),
                rs.getString("step_name"), rs.getString("mode"), rs.getInt("round_no"),
                rs.getObject("assignee_user_id", UUID.class),
                rs.getString("assignee_name"), rs.getString("status"), rs.getString("decision"),
                rs.getString("opinion"), rs.getTimestamp("created_at").toInstant(),
                instant(rs.getTimestamp("decided_at"))), actor.tenantId(), instanceId);
        List<Trace> traces = jdbc.query("""
                SELECT tr.action, tr.actor_user_id, u.display_name actor_name, tr.opinion, tr.from_step, tr.to_step,
                       tr.from_status, tr.to_status, tr.device_id, tr.session_id, tr.request_id, tr.created_at
                FROM approval_traces tr JOIN identity_user_projection u ON u.id = tr.actor_user_id AND u.tenant_id = tr.tenant_id
                WHERE tr.tenant_id = ? AND tr.instance_id = ? ORDER BY tr.sequence
                """, (rs, number) -> new Trace(rs.getString("action"), rs.getObject("actor_user_id", UUID.class),
                rs.getString("actor_name"), rs.getString("opinion"), (Integer) rs.getObject("from_step"),
                (Integer) rs.getObject("to_step"), rs.getString("from_status"), rs.getString("to_status"),
                rs.getObject("device_id", UUID.class), rs.getObject("session_id", UUID.class),
                rs.getString("request_id"), rs.getTimestamp("created_at").toInstant()), actor.tenantId(), instanceId);
        List<Attachment> attachments = new ArrayList<>();
        for (UUID fileId : jdbc.queryForList("""
                SELECT a.file_id FROM approval_attachments a
                WHERE a.tenant_id = ? AND a.instance_id = ? ORDER BY a.attached_at, a.file_id
                """, UUID.class, actor.tenantId(), instanceId)) {
            try {
                SecureFileAccess.FileDescriptor file = secureFileAccess.require(actor, fileId,
                        Permission.VIEW_METADATA);
                attachments.add(new Attachment(file.id(), file.displayName(), file.mediaType(), file.sizeBytes(),
                        file.previewSupported(), file.permissions()));
            } catch (ResponseStatusException exception) {
                if (exception.getStatusCode().value() != 404) throw exception;
            }
        }
        return new Instance((UUID) row.get("id"), (UUID) row.get("definition_id"),
                (String) row.get("definition_name"), ((Number) row.get("version_no")).intValue(),
                (UUID) row.get("applicant_user_id"), (String) row.get("applicant_name"), (String) row.get("title"),
                read((String) row.get("form_data_json"), FORM_DATA), (String) row.get("status"),
                ((Number) row.get("current_step")).intValue(), ((Timestamp) row.get("submitted_at")).toInstant(),
                instant((Timestamp) row.get("completed_at")), taskDetails, traces, attachments);
    }

    @Transactional
    public Instance decide(AuthPrincipal actor, UUID taskId, String decision, String opinion, String requestId) {
        String cleanDecision = decision == null ? "" : decision.trim().toUpperCase();
        if (!Set.of("APPROVE", "REJECT").contains(cleanDecision)) {
            throw badRequest("decision 只能是 APPROVE 或 REJECT");
        }
        String cleanOpinion = required(opinion, "审批意见", 1000);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT t.*, i.status instance_status, i.current_step, i.form_data_json, v.flow_schema_json
                FROM approval_tasks t
                JOIN approval_instances i ON i.id = t.instance_id AND i.tenant_id = t.tenant_id
                JOIN approval_definition_versions v ON v.id = i.definition_version_id AND v.tenant_id = i.tenant_id
                WHERE t.id = ? AND t.tenant_id = ? AND t.assignee_user_id = ? FOR UPDATE OF t, i
                """, taskId, actor.tenantId(), actor.userId());
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "待办不存在");
        }
        Map<String, Object> task = rows.getFirst();
        if (!"PENDING".equals(task.get("status")) || !"PENDING".equals(task.get("instance_status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "待办已处理或审批已结束");
        }
        UUID instanceId = (UUID) task.get("instance_id");
        int stepIndex = ((Number) task.get("step_index")).intValue();
        jdbc.update("""
                UPDATE approval_tasks SET status = ?, decision = ?, opinion = ?, decided_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """, "APPROVE".equals(cleanDecision) ? "APPROVED" : "REJECTED", cleanDecision, cleanOpinion,
                taskId);
        trace(actor, instanceId, cleanDecision.equals("APPROVE") ? "TASK_APPROVED" : "TASK_REJECTED",
                cleanOpinion, stepIndex, stepIndex, "PENDING", "PENDING", requestId);
        if ("REJECT".equals(cleanDecision)) {
            finishRejected(actor, instanceId, stepIndex, requestId);
        } else {
            String mode = (String) task.get("mode");
            boolean complete = !"ALL".equals(mode) || jdbc.queryForObject("""
                    SELECT COUNT(*) = 0 FROM approval_tasks
                    WHERE tenant_id = ? AND instance_id = ? AND step_index = ? AND status = 'PENDING'
                    """, Boolean.class, actor.tenantId(), instanceId, stepIndex);
            if (complete) {
                if ("ANY".equals(mode)) {
                    jdbc.update("""
                            UPDATE approval_tasks SET status = 'CANCELLED', decided_at = CURRENT_TIMESTAMP
                            WHERE tenant_id = ? AND instance_id = ? AND step_index = ? AND status = 'PENDING'
                            """, actor.tenantId(), instanceId, stepIndex);
                }
                FlowSchema flow = read((String) task.get("flow_schema_json"), FLOW_SCHEMA);
                Map<String, Object> formData = read((String) task.get("form_data_json"), FORM_DATA);
                moveToNextStep(actor, instanceId, flow, formData, stepIndex, requestId);
                grantAttachments(actor, instanceId, currentPendingAssignees(actor, instanceId), requestId);
            }
        }
        publishTerminalStatus(actor, instanceId, requestId);
        audit(actor, "APPROVAL_TASK_DECIDED", "APPROVAL_TASK", taskId, requestId);
        return instance(actor, instanceId);
    }

    @Transactional
    public Instance withdraw(AuthPrincipal actor, UUID instanceId, String reason, String confirmation,
            String requestId) {
        if (!"WITHDRAW_APPROVAL".equals(confirmation)) throw badRequest("确认词必须为 WITHDRAW_APPROVAL");
        String cleanReason = required(reason, "撤回原因", 1000);
        int changed = jdbc.update("""
                UPDATE approval_instances SET status = 'WITHDRAWN', completed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND tenant_id = ? AND applicant_user_id = ? AND status = 'PENDING'
                """, instanceId, actor.tenantId(), actor.userId());
        if (changed == 0) {
            Map<String, Object> row = requireApplicantInstance(actor, instanceId);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "PENDING".equals(row.get("status")) ? "只有申请人可以撤回" : "审批已结束，不能撤回");
        }
        jdbc.update("""
                UPDATE approval_tasks SET status = 'CANCELLED', decided_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND instance_id = ? AND status = 'PENDING'
                """, actor.tenantId(), instanceId);
        trace(actor, instanceId, "INSTANCE_WITHDRAWN", cleanReason, null, null, "PENDING", "WITHDRAWN",
                requestId);
        publishTerminalStatus(actor, instanceId, requestId);
        audit(actor, "APPROVAL_INSTANCE_WITHDRAWN", "APPROVAL_INSTANCE", instanceId, requestId);
        return instance(actor, instanceId);
    }

    @Transactional
    public Instance remind(AuthPrincipal actor, UUID instanceId, String requestId) {
        Map<String, Object> instance = requireApplicantInstance(actor, instanceId);
        if (!actor.userId().equals(instance.get("applicant_user_id"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有申请人可以催办");
        }
        if (!"PENDING".equals(instance.get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "审批已结束，不能催办");
        }
        Boolean recent = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM approval_traces WHERE tenant_id = ? AND instance_id = ?
                    AND action = 'REMINDER_SENT' AND created_at > CURRENT_TIMESTAMP - INTERVAL '5 minutes')
                """, Boolean.class, actor.tenantId(), instanceId);
        if (Boolean.TRUE.equals(recent)) throw new ResponseStatusException(HttpStatus.CONFLICT, "五分钟内请勿重复催办");
        List<UUID> assignees = jdbc.queryForList("""
                SELECT DISTINCT assignee_user_id FROM approval_tasks
                WHERE tenant_id = ? AND instance_id = ? AND status = 'PENDING'
                """, UUID.class, actor.tenantId(), instanceId);
        if (assignees.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "审批当前没有可催办待办");
        for (UUID assignee : assignees) {
            notificationPublisher.publish(actor.tenantId(), assignee, "APPROVAL_REMINDER", actor.userId(),
                    "APPROVAL", instanceId, "有一项审批等待处理");
        }
        trace(actor, instanceId, "REMINDER_SENT", "已提醒当前审批人", null, null, "PENDING", "PENDING",
                requestId);
        audit(actor, "APPROVAL_REMINDER_SENT", "APPROVAL_INSTANCE", instanceId, requestId);
        return instance(actor, instanceId);
    }

    @Transactional
    public Instance transfer(AuthPrincipal actor, UUID taskId, UUID toUserId, String reason, String requestId) {
        if (toUserId == null) throw badRequest("接收人不能为空");
        String cleanReason = required(reason, "转交原因", 1000);
        if (actor.userId().equals(toUserId)) throw badRequest("不能转交给自己");
        requireActiveUsers(actor, List.of(toUserId));
        List<Map<String, Object>> tasks = jdbc.queryForList("""
                SELECT t.id, t.instance_id, t.status, i.status instance_status
                FROM approval_tasks t JOIN approval_instances i
                    ON i.id = t.instance_id AND i.tenant_id = t.tenant_id
                WHERE t.id = ? AND t.tenant_id = ? AND t.assignee_user_id = ? FOR UPDATE OF t, i
                """, taskId, actor.tenantId(), actor.userId());
        if (tasks.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "待办不存在");
        Map<String, Object> task = tasks.getFirst();
        if (!"PENDING".equals(task.get("status")) || !"PENDING".equals(task.get("instance_status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "待办已处理或审批已结束");
        }
        UUID instanceId = (UUID) task.get("instance_id");
        Boolean duplicate = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM approval_tasks source JOIN approval_tasks target
                    ON target.tenant_id = source.tenant_id AND target.instance_id = source.instance_id
                    AND target.step_index = source.step_index
                    WHERE source.id = ? AND target.assignee_user_id = ? AND target.status = 'PENDING')
                """, Boolean.class, taskId, toUserId);
        if (Boolean.TRUE.equals(duplicate)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "接收人已是当前节点审批人");
        }
        jdbc.update("UPDATE approval_tasks SET assignee_user_id = ? WHERE id = ?", toUserId, taskId);
        jdbc.update("""
                INSERT INTO approval_task_transfers
                    (id, tenant_id, instance_id, task_id, from_user_id, to_user_id, reason, transferred_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), actor.tenantId(), instanceId, taskId, actor.userId(), toUserId, cleanReason,
                actor.userId());
        notificationPublisher.publish(actor.tenantId(), toUserId, "APPROVAL_TRANSFERRED", actor.userId(),
                "APPROVAL", instanceId, "有一项审批已转交给你");
        grantAttachments(actor, instanceId, List.of(toUserId), requestId);
        trace(actor, instanceId, "TASK_TRANSFERRED", cleanReason, null, null, "PENDING", "PENDING", requestId);
        audit(actor, "APPROVAL_TASK_TRANSFERRED", "APPROVAL_TASK", taskId, requestId);
        return instance(actor, instanceId);
    }

    @Transactional
    public Instance returnToPrevious(AuthPrincipal actor, UUID taskId, String reason, String confirmation,
            String requestId) {
        if (!"RETURN_APPROVAL_TASK".equals(confirmation)) {
            throw badRequest("确认词必须为 RETURN_APPROVAL_TASK");
        }
        String cleanReason = required(reason, "退回原因", 1000);
        List<Map<String, Object>> tasks = jdbc.queryForList("""
                SELECT t.id, t.instance_id, t.step_index, t.status, i.status instance_status,
                       i.form_data_json, v.flow_schema_json
                FROM approval_tasks t
                JOIN approval_instances i ON i.id = t.instance_id AND i.tenant_id = t.tenant_id
                JOIN approval_definition_versions v ON v.id = i.definition_version_id AND v.tenant_id = i.tenant_id
                WHERE t.id = ? AND t.tenant_id = ? AND t.assignee_user_id = ? FOR UPDATE OF t, i
                """, taskId, actor.tenantId(), actor.userId());
        if (tasks.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "待办不存在");
        Map<String, Object> task = tasks.getFirst();
        if (!"PENDING".equals(task.get("status")) || !"PENDING".equals(task.get("instance_status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "待办已处理或审批已结束");
        }
        int currentStep = ((Number) task.get("step_index")).intValue();
        FlowSchema flow = read((String) task.get("flow_schema_json"), FLOW_SCHEMA);
        Map<String, Object> formData = read((String) task.get("form_data_json"), FORM_DATA);
        int previousStep = previousEffectiveStep(flow, formData, currentStep);
        if (previousStep < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前节点之前没有可退回的审批节点");
        }
        UUID instanceId = (UUID) task.get("instance_id");
        jdbc.update("""
                UPDATE approval_tasks SET status = 'CANCELLED', decided_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND instance_id = ? AND step_index = ? AND status = 'PENDING'
                """, actor.tenantId(), instanceId, currentStep);
        jdbc.update("""
                UPDATE approval_instances SET current_step = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND tenant_id = ? AND status = 'PENDING'
                """, previousStep, instanceId, actor.tenantId());
        FlowStep target = flow.steps().get(previousStep);
        createStepTasks(actor, instanceId, previousStep, target);
        grantAttachments(actor, instanceId, target.approverUserIds(), requestId);
        for (UUID assignee : target.approverUserIds()) {
            notificationPublisher.publish(actor.tenantId(), assignee, "APPROVAL_RETURNED", actor.userId(),
                    "APPROVAL", instanceId, "有一项审批已退回等待重新处理");
        }
        trace(actor, instanceId, "TASK_RETURNED", cleanReason, currentStep, previousStep, "PENDING", "PENDING",
                requestId);
        audit(actor, "APPROVAL_TASK_RETURNED", "APPROVAL_TASK", taskId, requestId);
        return instance(actor, instanceId);
    }

    @Transactional
    public Instance countersign(AuthPrincipal actor, UUID taskId, UUID userId, String reason, String requestId) {
        if (userId == null) throw badRequest("加签人不能为空");
        if (actor.userId().equals(userId)) throw badRequest("不能给自己加签");
        String cleanReason = required(reason, "加签原因", 1000);
        requireActiveUsers(actor, List.of(userId));
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT t.id, t.instance_id, t.step_index, t.step_name, t.round_no, t.status,
                       i.status instance_status, i.applicant_user_id
                FROM approval_tasks t JOIN approval_instances i
                    ON i.id = t.instance_id AND i.tenant_id = t.tenant_id
                WHERE t.id = ? AND t.tenant_id = ? AND t.assignee_user_id = ? FOR UPDATE OF t, i
                """, taskId, actor.tenantId(), actor.userId());
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "待办不存在");
        Map<String, Object> task = rows.getFirst();
        if (!"PENDING".equals(task.get("status")) || !"PENDING".equals(task.get("instance_status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "待办已处理或审批已结束");
        }
        if (userId.equals(task.get("applicant_user_id"))) {
            throw badRequest("不能将审批申请人加签为处理人");
        }
        UUID instanceId = (UUID) task.get("instance_id");
        int stepIndex = ((Number) task.get("step_index")).intValue();
        int round = ((Number) task.get("round_no")).intValue();
        Boolean duplicate = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM approval_tasks WHERE tenant_id = ? AND instance_id = ?
                    AND step_index = ? AND round_no = ? AND assignee_user_id = ?)
                """, Boolean.class, actor.tenantId(), instanceId, stepIndex, round, userId);
        if (Boolean.TRUE.equals(duplicate)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该成员已在本轮审批中");
        }
        jdbc.update("""
                UPDATE approval_tasks SET mode = 'ALL' WHERE tenant_id = ? AND instance_id = ?
                    AND step_index = ? AND round_no = ? AND status = 'PENDING'
                """, actor.tenantId(), instanceId, stepIndex, round);
        UUID addedTaskId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO approval_tasks
                    (id, tenant_id, instance_id, step_index, step_name, mode, assignee_user_id, round_no)
                VALUES (?, ?, ?, ?, ?, 'ALL', ?, ?)
                """, addedTaskId, actor.tenantId(), instanceId, stepIndex, task.get("step_name"), userId, round);
        jdbc.update("""
                INSERT INTO approval_task_countersigns
                    (id, tenant_id, instance_id, source_task_id, added_task_id, added_user_id, reason, added_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), actor.tenantId(), instanceId, taskId, addedTaskId, userId, cleanReason,
                actor.userId());
        notificationPublisher.publish(actor.tenantId(), userId, "APPROVAL_COUNTERSIGNED", actor.userId(),
                "APPROVAL", instanceId, "有一项审批已邀请你会签");
        grantAttachments(actor, instanceId, List.of(userId), requestId);
        trace(actor, instanceId, "TASK_COUNTERSIGNED", cleanReason, stepIndex, stepIndex, "PENDING", "PENDING",
                requestId);
        audit(actor, "APPROVAL_TASK_COUNTERSIGNED", "APPROVAL_TASK", taskId, requestId);
        return instance(actor, instanceId);
    }

    private int previousEffectiveStep(FlowSchema flow, Map<String, Object> formData, int currentStep) {
        for (int index = currentStep - 1; index >= 0; index--) {
            if (matches(flow.steps().get(index).condition(), formData)) return index;
        }
        return -1;
    }

    private void moveToNextStep(AuthPrincipal actor, UUID instanceId, FlowSchema flow, Map<String, Object> formData,
            int completedStep, String requestId) {
        for (int index = completedStep + 1; index < flow.steps().size(); index++) {
            FlowStep step = flow.steps().get(index);
            if (!matches(step.condition(), formData)) {
                trace(actor, instanceId, "STEP_SKIPPED", "条件不满足：" + step.name(), index, index + 1,
                        "PENDING", "PENDING", requestId);
                continue;
            }
            jdbc.update("UPDATE approval_instances SET current_step = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    index, instanceId);
            createStepTasks(actor, instanceId, index, step);
            trace(actor, instanceId, "STEP_STARTED", step.name(), completedStep, index, "PENDING", "PENDING",
                    requestId);
            return;
        }
        jdbc.update("""
                UPDATE approval_instances SET status = 'APPROVED', completed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP WHERE id = ?
                """, instanceId);
        trace(actor, instanceId, "INSTANCE_APPROVED", "全部节点已通过", completedStep, null, "PENDING",
                "APPROVED", requestId);
    }

    private void createStepTasks(AuthPrincipal actor, UUID instanceId, int stepIndex, FlowStep step) {
        Integer round = jdbc.queryForObject("""
                SELECT COALESCE(MAX(round_no), 0) + 1 FROM approval_tasks
                WHERE tenant_id = ? AND instance_id = ? AND step_index = ?
                """, Integer.class, actor.tenantId(), instanceId, stepIndex);
        if (round == null) throw new IllegalStateException("审批节点轮次生成失败");
        for (UUID assignee : step.approverUserIds()) {
            jdbc.update("""
                    INSERT INTO approval_tasks
                        (id, tenant_id, instance_id, step_index, step_name, mode, assignee_user_id, round_no)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), actor.tenantId(), instanceId, stepIndex, step.name(), step.mode(),
                    assignee, round);
        }
    }

    private List<UUID> currentPendingAssignees(AuthPrincipal actor, UUID instanceId) {
        return jdbc.queryForList("""
                SELECT DISTINCT assignee_user_id FROM approval_tasks
                WHERE tenant_id = ? AND instance_id = ? AND status = 'PENDING'
                """, UUID.class, actor.tenantId(), instanceId);
    }

    private void grantAttachments(AuthPrincipal actor, UUID instanceId, List<UUID> userIds, String requestId) {
        if (userIds.isEmpty()) return;
        List<UUID> fileIds = jdbc.queryForList("""
                SELECT file_id FROM approval_attachments WHERE tenant_id = ? AND instance_id = ?
                """, UUID.class, actor.tenantId(), instanceId);
        // Match the file module's multi-file lock order when approval instances share attachments.
        for (UUID fileId : fileIds.stream().sorted().toList()) {
            secureFileAccess.grantForApproval(actor, fileId, instanceId, userIds, requestId);
        }
    }

    private void finishRejected(AuthPrincipal actor, UUID instanceId, int stepIndex, String requestId) {
        jdbc.update("""
                UPDATE approval_tasks SET status = 'CANCELLED', decided_at = CURRENT_TIMESTAMP
                WHERE tenant_id = ? AND instance_id = ? AND status = 'PENDING'
                """, actor.tenantId(), instanceId);
        jdbc.update("""
                UPDATE approval_instances SET status = 'REJECTED', completed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP WHERE id = ?
                """, instanceId);
        trace(actor, instanceId, "INSTANCE_REJECTED", "审批已拒绝", stepIndex, null, "PENDING", "REJECTED",
                requestId);
    }

    private void publishTerminalStatus(AuthPrincipal actor, UUID instanceId, String requestId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT applicant_user_id, status FROM approval_instances "
                + "WHERE id = ? AND tenant_id = ?", instanceId, actor.tenantId());
        if (rows.isEmpty()) return;
        String status = (String) rows.getFirst().get("status");
        if (!Set.of("APPROVED", "REJECTED", "WITHDRAWN").contains(status)) return;
        eventPublisher.publishEvent(new ApprovalStatusChanged(actor.tenantId(), instanceId,
                (UUID) rows.getFirst().get("applicant_user_id"), status, actor.userId(), actor.deviceId(),
                actor.sessionId(), requestId));
    }

    private ValidatedDraft validateDraft(AuthPrincipal actor, DefinitionDraft draft) {
        if (draft == null) {
            throw badRequest("审批定义不能为空");
        }
        String name = required(draft.name(), "流程名称", 120);
        String description = optional(draft.description(), 500);
        List<FormField> fields = draft.fields() == null ? List.of() : draft.fields();
        if (fields.isEmpty() || fields.size() > 50) {
            throw badRequest("表单字段数量必须为 1 至 50");
        }
        Set<String> keys = new LinkedHashSet<>();
        List<FormField> cleanFields = new ArrayList<>();
        for (FormField field : fields) {
            if (field == null) throw badRequest("表单字段不能为空");
            String key = required(field.key(), "字段标识", 60);
            if (!key.matches("[A-Za-z][A-Za-z0-9_]*") || !keys.add(key)) {
                throw badRequest("字段标识必须唯一且以字母开头，只能包含字母、数字和下划线");
            }
            String type = required(field.type(), "字段类型", 20).toUpperCase();
            if (!Set.of("TEXT", "NUMBER", "DATE", "SELECT").contains(type)) {
                throw badRequest("字段类型只能是 TEXT、NUMBER、DATE 或 SELECT");
            }
            List<String> options = field.options() == null ? List.of() : field.options().stream()
                    .map(value -> required(value, "选项", 100)).distinct().toList();
            if ("SELECT".equals(type) && options.isEmpty()) {
                throw badRequest("选择字段必须配置选项");
            }
            cleanFields.add(new FormField(key, required(field.label(), "字段名称", 100), type, field.required(),
                    options));
        }
        List<FlowStep> steps = draft.steps() == null ? List.of() : draft.steps();
        if (steps.isEmpty() || steps.size() > 20) {
            throw badRequest("审批节点数量必须为 1 至 20");
        }
        List<FlowStep> cleanSteps = new ArrayList<>();
        for (FlowStep step : steps) {
            if (step == null) throw badRequest("审批节点不能为空");
            String mode = required(step.mode(), "节点模式", 20).toUpperCase();
            if (!Set.of("SINGLE", "ANY", "ALL").contains(mode)) {
                throw badRequest("节点模式只能是 SINGLE、ANY 或 ALL");
            }
            List<UUID> approvers = step.approverUserIds() == null ? List.of()
                    : new ArrayList<>(new LinkedHashSet<>(step.approverUserIds()));
            if (approvers.isEmpty() || approvers.size() > 50 || ("SINGLE".equals(mode) && approvers.size() != 1)) {
                throw badRequest("单人节点必须有 1 名审批人，或签/会签节点必须至少有 1 名审批人");
            }
            requireActiveUsers(actor, approvers);
            Condition condition = cleanCondition(step.condition(), keys);
            cleanSteps.add(new FlowStep(required(step.name(), "节点名称", 120), mode, approvers, condition));
        }
        List<UUID> watchers = draft.watcherUserIds() == null ? List.of()
                : new ArrayList<>(new LinkedHashSet<>(draft.watcherUserIds()));
        if (watchers.size() > 100) throw badRequest("抄送人不能超过 100 人");
        requireActiveUsers(actor, watchers);
        return new ValidatedDraft(name, description, cleanFields, new FlowSchema(cleanSteps, watchers));
    }

    private Condition cleanCondition(Condition condition, Set<String> keys) {
        if (condition == null || condition.fieldKey() == null || condition.fieldKey().isBlank()) return null;
        String field = required(condition.fieldKey(), "条件字段", 60);
        if (!keys.contains(field)) throw badRequest("条件引用了不存在的表单字段");
        String operator = required(condition.operator(), "条件操作符", 10).toUpperCase();
        if (!Set.of("EQ", "NE", "GT", "GTE", "LT", "LTE").contains(operator)) {
            throw badRequest("条件操作符无效");
        }
        return new Condition(field, operator, required(condition.value(), "条件值", 200));
    }

    private Map<String, Object> validateFormData(List<FormField> fields, Map<String, Object> formData) {
        Map<String, Object> source = formData == null ? Map.of() : formData;
        Map<String, Object> clean = new LinkedHashMap<>();
        Set<String> allowed = new LinkedHashSet<>();
        for (FormField field : fields) {
            allowed.add(field.key());
            Object value = source.get(field.key());
            if (field.required() && (value == null || value.toString().isBlank())) {
                throw badRequest(field.label() + " 为必填项");
            }
            if (value == null || value.toString().isBlank()) continue;
            String text = value.toString().trim();
            if (text.length() > 2000) throw badRequest(field.label() + " 内容过长");
            if ("NUMBER".equals(field.type())) {
                try { new BigDecimal(text); } catch (NumberFormatException exception) {
                    throw badRequest(field.label() + " 必须是数字");
                }
            }
            if ("SELECT".equals(field.type()) && !field.options().contains(text)) {
                throw badRequest(field.label() + " 选项无效");
            }
            clean.put(field.key(), text);
        }
        if (!allowed.containsAll(source.keySet())) throw badRequest("表单包含未定义字段");
        return clean;
    }

    private boolean matches(Condition condition, Map<String, Object> data) {
        if (condition == null) return true;
        String actual = data.get(condition.fieldKey()) == null ? "" : data.get(condition.fieldKey()).toString();
        return switch (condition.operator()) {
            case "EQ" -> actual.equals(condition.value());
            case "NE" -> !actual.equals(condition.value());
            case "GT" -> decimal(actual).compareTo(decimal(condition.value())) > 0;
            case "GTE" -> decimal(actual).compareTo(decimal(condition.value())) >= 0;
            case "LT" -> decimal(actual).compareTo(decimal(condition.value())) < 0;
            case "LTE" -> decimal(actual).compareTo(decimal(condition.value())) <= 0;
            default -> false;
        };
    }

    private BigDecimal decimal(String value) {
        try { return new BigDecimal(value); } catch (NumberFormatException exception) { return BigDecimal.ZERO; }
    }

    private void saveDraft(AuthPrincipal actor, UUID definitionId, ValidatedDraft draft) {
        jdbc.update("""
                INSERT INTO approval_drafts
                    (definition_id, tenant_id, form_schema_json, flow_schema_json, updated_by)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (definition_id) DO UPDATE SET form_schema_json = EXCLUDED.form_schema_json,
                    flow_schema_json = EXCLUDED.flow_schema_json, updated_by = EXCLUDED.updated_by,
                    updated_at = CURRENT_TIMESTAMP
                """, definitionId, actor.tenantId(), json(draft.fields()), json(draft.flow()), actor.userId());
    }

    private Map<String, Object> requireDefinition(AuthPrincipal actor, UUID definitionId, boolean allowUnpublished) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, description, status, current_version FROM approval_definitions
                WHERE id = ? AND tenant_id = ?
                """, definitionId, actor.tenantId());
        if (rows.isEmpty() || (!allowUnpublished && !"PUBLISHED".equals(rows.getFirst().get("status")))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "审批定义不存在");
        }
        return rows.getFirst();
    }

    private Map<String, Object> requireApplicantInstance(AuthPrincipal actor, UUID instanceId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, applicant_user_id, status FROM approval_instances
                WHERE id = ? AND tenant_id = ?
                """, instanceId, actor.tenantId());
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "审批实例不存在");
        return rows.getFirst();
    }

    private void requireActiveUsers(AuthPrincipal actor, List<UUID> userIds) {
        if (userIds.isEmpty()) return;
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM identity_user_projection WHERE tenant_id = ? AND status = 'ACTIVE' AND id = ANY (?::uuid[])
                """, Integer.class, actor.tenantId(), userIds.toArray(UUID[]::new));
        if (count == null || count != userIds.size()) throw badRequest("审批人或抄送人必须是本企业在职成员");
    }

    private void requireAdmin(AuthPrincipal actor) {
        if (!actor.isTenantAdmin()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅企业管理员可管理审批定义");
    }

    private void trace(AuthPrincipal actor, UUID instanceId, String action, String opinion, Integer fromStep,
            Integer toStep, String fromStatus, String toStatus, String requestId) {
        Integer sequence = jdbc.queryForObject("""
                UPDATE approval_instances SET trace_sequence = trace_sequence + 1
                WHERE id = ? AND tenant_id = ? RETURNING trace_sequence
                """, Integer.class, instanceId, actor.tenantId());
        if (sequence == null) throw new IllegalStateException("审批实例轨迹序号生成失败");
        jdbc.update("""
                INSERT INTO approval_traces
                    (id, tenant_id, instance_id, actor_user_id, action, opinion, from_step, to_step,
                     from_status, to_status, device_id, session_id, request_id, sequence)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), actor.tenantId(), instanceId, actor.userId(), action, opinion, fromStep,
                toStep, fromStatus, toStatus, actor.deviceId(), actor.sessionId(), requestId, sequence);
    }

    private void audit(AuthPrincipal actor, String event, String targetType, UUID targetId, String requestId) {
        auditLog.append(actor, event, targetType, targetId, requestId);
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (JacksonException exception) { throw new IllegalStateException("无法保存审批定义", exception); }
    }

    private <T> T read(String value, TypeReference<T> type) {
        try { return objectMapper.readValue(value, type); }
        catch (JacksonException exception) { throw new IllegalStateException("审批定义数据损坏", exception); }
    }

    private String required(String value, String label, int max) {
        String clean = value == null ? "" : value.trim();
        if (clean.isEmpty() || clean.length() > max) throw badRequest(label + "不能为空且不能超过 " + max + " 个字符");
        return clean;
    }

    private String optional(String value, int max) {
        String clean = value == null ? "" : value.trim();
        if (clean.length() > max) throw badRequest("内容不能超过 " + max + " 个字符");
        return clean;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }

    private record ValidatedDraft(String name, String description, List<FormField> fields, FlowSchema flow) { }
    private record FlowSchema(List<FlowStep> steps, List<UUID> watcherUserIds) { }

    private record Template(String code, String name, String description, List<FormField> fields) { }
}
