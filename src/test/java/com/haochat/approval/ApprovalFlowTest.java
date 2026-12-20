package com.haochat.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.approval.ApprovalService.Condition;
import com.haochat.approval.ApprovalService.DefinitionDraft;
import com.haochat.approval.ApprovalService.FlowStep;
import com.haochat.approval.ApprovalService.FormField;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import com.haochat.file.SecureFileService;
import com.haochat.file.api.SecureFileAccess.Permission;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.Instant;
import java.sql.Timestamp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class ApprovalFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired
    private IdentityService identityService;

    @Autowired
    private ApprovalService approvalService;

    @Autowired
    private SecureFileService secureFileService;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM approval_traces");
        jdbc.execute("DELETE FROM approval_watchers");
        jdbc.execute("DELETE FROM approval_attachments");
        jdbc.execute("DELETE FROM approval_task_countersigns");
        jdbc.execute("DELETE FROM approval_task_transfers");
        jdbc.execute("DELETE FROM approval_tasks");
        jdbc.execute("DELETE FROM approval_instances");
        jdbc.execute("DELETE FROM approval_drafts");
        jdbc.execute("DELETE FROM approval_definition_versions");
        jdbc.execute("DELETE FROM approval_definitions");
        jdbc.execute("DELETE FROM in_app_notifications");
        jdbc.execute("DELETE FROM group_messages");
        jdbc.execute("DELETE FROM group_members");
        jdbc.execute("DELETE FROM group_chats");
        jdbc.execute("DELETE FROM realtime_connection_tickets");
        jdbc.execute("DELETE FROM direct_messages");
        jdbc.execute("DELETE FROM direct_conversation_members");
        jdbc.execute("DELETE FROM direct_conversations");
        jdbc.execute("DELETE FROM organization_role_assignments");
        jdbc.execute("DELETE FROM organization_role_permissions");
        jdbc.execute("DELETE FROM organization_roles");
        jdbc.execute("DELETE FROM department_memberships");
        jdbc.execute("DELETE FROM positions");
        jdbc.execute("DELETE FROM departments");
        jdbc.execute("DELETE FROM audit_events");
        jdbc.execute("DELETE FROM file_access_tickets");
        jdbc.execute("DELETE FROM file_permissions");
        jdbc.execute("DELETE FROM file_versions");
        jdbc.execute("DELETE FROM stored_files");
        jdbc.execute("DELETE FROM auth_sessions");
        jdbc.execute("DELETE FROM identity_verification_challenges");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
    }

    @Test
    void publishedVersionIsFrozenAndDisableDoesNotInterruptRunningInstance() {
        Users users = users("approval-version");
        ApprovalService.Definition definition = approvalService.createDefinition(users.owner(),
                draft(List.of(step("直属负责人", "SINGLE", users.first()))), "create-v1");
        approvalService.publish(users.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION", "publish-v1");

        ApprovalService.Instance running = approvalService.submit(users.applicant(), definition.id(), "采购申请",
                Map.of("amount", "80", "reason", "键盘"), "submit-v1");

        approvalService.updateDraft(users.owner(), definition.id(),
                draft(List.of(step("财务负责人", "SINGLE", users.second()))), "edit-v2");
        ApprovalService.Definition secondVersion = approvalService.publish(users.owner(), definition.id(),
                "PUBLISH_APPROVAL_DEFINITION", "publish-v2");
        approvalService.disable(users.owner(), definition.id(), "DISABLE_APPROVAL_DEFINITION", "disable");

        assertThat(running.definitionVersion()).isEqualTo(1);
        assertThat(secondVersion.currentVersion()).isEqualTo(2);
        assertThat(approvalService.tasks(users.first())).extracting(ApprovalService.Task::instanceId)
                .containsExactly(running.id());
        assertThat(approvalService.tasks(users.second())).isEmpty();

        UUID taskId = approvalService.tasks(users.first()).getFirst().id();
        ApprovalService.Instance completed = approvalService.decide(users.first(), taskId, "APPROVE", "同意",
                "approve-v1");
        assertThat(completed.status()).isEqualTo("APPROVED");
        assertThat(completed.definitionVersion()).isEqualTo(1);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.submit(users.applicant(), definition.id(), "停用后提交",
                        Map.of("amount", "10", "reason", "测试"), "disabled-submit"))
                .getStatusCode().value()).isIn(404, 409);
    }

    @Test
    void conditionsSingleAnyAndAllAdvanceCorrectlyAndKeepTraceContext() {
        Users users = users("approval-modes");
        List<FlowStep> steps = List.of(
                new FlowStep("高额加签", "SINGLE", List.of(users.owner().userId()),
                        new Condition("amount", "GT", "100")),
                step("直属负责人", "SINGLE", users.first()),
                new FlowStep("部门或签", "ANY", List.of(users.second().userId(), users.third().userId()), null),
                new FlowStep("财务会签", "ALL", List.of(users.first().userId(), users.second().userId()), null));
        ApprovalService.Definition definition = approvalService.createDefinition(users.owner(),
                draft(steps, List.of(users.watcher().userId())), "create");
        approvalService.publish(users.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION", "publish");

        ApprovalService.Instance submitted = approvalService.submit(users.applicant(), definition.id(), "差旅报销",
                Map.of("amount", "80", "reason", "客户拜访"), "submit-request");
        assertThat(approvalService.instances(users.applicant(), "MINE"))
                .extracting(ApprovalService.InstanceSummary::id).containsExactly(submitted.id());
        assertThat(approvalService.instances(users.first(), "TASKS"))
                .extracting(ApprovalService.InstanceSummary::id).containsExactly(submitted.id());
        assertThat(approvalService.instances(users.watcher(), "WATCHING"))
                .extracting(ApprovalService.InstanceSummary::id).containsExactly(submitted.id());
        assertThat(submitted.currentStep()).isEqualTo(1);
        assertThat(submitted.traces()).extracting(ApprovalService.Trace::action)
                .containsSubsequence("SUBMITTED", "STEP_SKIPPED", "STEP_STARTED");
        assertThat(approvalService.instance(users.watcher(), submitted.id()).id()).isEqualTo(submitted.id());
        assertNotVisible(users.owner(), submitted.id());

        approvalService.decide(users.first(), task(users.first(), 1).id(), "APPROVE", "直属同意", "single-ok");
        ApprovalService.Task anyWinner = task(users.second(), 2);
        UUID cancelledTask = task(users.third(), 2).id();
        approvalService.decide(users.second(), anyWinner.id(), "APPROVE", "或签同意", "any-ok");
        assertThat(jdbc.queryForObject("SELECT status FROM approval_tasks WHERE id = ?", String.class, cancelledTask))
                .isEqualTo("CANCELLED");

        approvalService.decide(users.first(), task(users.first(), 3).id(), "APPROVE", "会签甲同意", "all-a");
        assertThat(approvalService.instance(users.applicant(), submitted.id()).status()).isEqualTo("PENDING");
        ApprovalService.Instance completed = approvalService.decide(users.second(), task(users.second(), 3).id(),
                "APPROVE", "会签乙同意", "all-b");
        assertThat(completed.status()).isEqualTo("APPROVED");
        assertThat(completed.traces()).filteredOn(trace -> "TASK_APPROVED".equals(trace.action()))
                .allSatisfy(trace -> {
                    assertThat(trace.deviceId()).isNotNull();
                    assertThat(trace.sessionId()).isNotNull();
                    assertThat(trace.requestId()).isNotBlank();
                });
        assertThat(completed.traces()).filteredOn(trace -> "SUBMITTED".equals(trace.action())).singleElement()
                .satisfies(trace -> {
                    assertThat(trace.deviceId()).isEqualTo(users.applicant().deviceId());
                    assertThat(trace.sessionId()).isEqualTo(users.applicant().sessionId());
                    assertThat(trace.requestId()).isEqualTo("submit-request");
                });
    }

    @Test
    void rejectionAndAuthorizationBoundariesFailClosed() {
        Users users = users("approval-reject");
        Users foreign = users("approval-foreign");
        DefinitionDraft draft = draft(List.of(step("审批", "SINGLE", users.first())));

        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.createDefinition(users.applicant(), draft, "member-create"))
                .getStatusCode().value()).isEqualTo(403);

        ApprovalService.Definition definition = approvalService.createDefinition(users.owner(), draft, "create");
        approvalService.publish(users.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION", "publish");
        ApprovalService.Instance submitted = approvalService.submit(users.applicant(), definition.id(), "请假申请",
                Map.of("amount", "1", "reason", "休假"), "submit");
        UUID taskId = approvalService.tasks(users.first()).getFirst().id();

        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.decide(users.second(), taskId, "APPROVE", "越权", "wrong-user"))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.instance(foreign.owner(), submitted.id())).getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.publish(foreign.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION",
                        "cross-tenant")).getStatusCode().value()).isEqualTo(404);

        ApprovalService.Instance rejected = approvalService.decide(users.first(), taskId, "REJECT", "资料不足",
                "reject");
        assertThat(rejected.status()).isEqualTo("REJECTED");
        assertThat(rejected.traces()).extracting(ApprovalService.Trace::action)
                .contains("TASK_REJECTED", "INSTANCE_REJECTED");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.decide(users.first(), taskId, "APPROVE", "重复决定", "duplicate"))
                .getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void applicantCanRemindAndWithdrawButOthersCannot() {
        Users users = users("approval-withdraw");
        Users foreign = users("approval-withdraw-foreign");
        ApprovalService.Definition definition = approvalService.createDefinition(users.owner(),
                draft(List.of(step("审批", "SINGLE", users.first()))), "create");
        approvalService.publish(users.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION", "publish");
        ApprovalService.Instance submitted = approvalService.submit(users.applicant(), definition.id(), "撤回测试",
                Map.of("amount", "20", "reason", "测试"), "submit");

        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.remind(users.second(), submitted.id(), "other-remind"))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.remind(foreign.owner(), submitted.id(), "cross-remind"))
                .getStatusCode().value()).isEqualTo(404);

        ApprovalService.Instance reminded = approvalService.remind(users.applicant(), submitted.id(), "remind");
        assertThat(reminded.traces()).extracting(ApprovalService.Trace::action).contains("REMINDER_SENT");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM in_app_notifications WHERE tenant_id = ? "
                + "AND user_id = ? AND notification_type = 'APPROVAL_REMINDER'", Integer.class,
                users.owner().tenantId(), users.first().userId())).isEqualTo(1);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.remind(users.applicant(), submitted.id(), "repeat-remind"))
                .getStatusCode().value()).isEqualTo(409);

        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.withdraw(users.second(), submitted.id(), "越权", "WITHDRAW_APPROVAL",
                        "other-withdraw")).getStatusCode().value()).isEqualTo(409);
        ApprovalService.Instance withdrawn = approvalService.withdraw(users.applicant(), submitted.id(), "不再需要",
                "WITHDRAW_APPROVAL", "withdraw");
        assertThat(withdrawn.status()).isEqualTo("WITHDRAWN");
        assertThat(withdrawn.tasks()).extracting(ApprovalService.TaskDetail::status).containsOnly("CANCELLED");
        assertThat(withdrawn.traces()).extracting(ApprovalService.Trace::action).contains("INSTANCE_WITHDRAWN");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.withdraw(users.applicant(), submitted.id(), "重复", "WITHDRAW_APPROVAL",
                        "repeat-withdraw")).getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void currentAssigneeCanTransferAndOnlyNewAssigneeCanDecide() {
        Users users = users("approval-transfer");
        ApprovalService.Definition definition = approvalService.createDefinition(users.owner(),
                draft(List.of(step("审批", "SINGLE", users.first()))), "create");
        approvalService.publish(users.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION", "publish");
        ApprovalService.Instance submitted = approvalService.submit(users.applicant(), definition.id(), "转交测试",
                Map.of("amount", "30", "reason", "测试"), "submit");
        UUID taskId = approvalService.tasks(users.first()).getFirst().id();

        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.transfer(users.second(), taskId, users.third().userId(), "越权", "wrong"))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.transfer(users.first(), taskId, users.first().userId(), "给自己", "self"))
                .getStatusCode().value()).isEqualTo(400);

        ApprovalService.Instance transferred = approvalService.transfer(users.first(), taskId, users.second().userId(),
                "由专业人员处理", "transfer");
        assertThat(approvalService.tasks(users.first())).isEmpty();
        assertThat(approvalService.tasks(users.second())).extracting(ApprovalService.Task::id).containsExactly(taskId);
        assertThat(approvalService.instance(users.first(), submitted.id()).id()).isEqualTo(submitted.id());
        assertThat(transferred.traces()).extracting(ApprovalService.Trace::action).contains("TASK_TRANSFERRED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM approval_task_transfers WHERE task_id = ? "
                + "AND from_user_id = ? AND to_user_id = ?", Integer.class, taskId, users.first().userId(),
                users.second().userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM in_app_notifications WHERE user_id = ? "
                + "AND notification_type = 'APPROVAL_TRANSFERRED'", Integer.class, users.second().userId()))
                .isEqualTo(1);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.decide(users.first(), taskId, "APPROVE", "旧处理人", "old-decide"))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(approvalService.decide(users.second(), taskId, "APPROVE", "新处理人同意", "new-decide")
                .status()).isEqualTo("APPROVED");
    }

    @Test
    void currentAssigneeCanReturnToPreviousEffectiveStepAndHistoryStaysImmutable() {
        Users users = users("approval-return");
        List<FlowStep> steps = List.of(
                step("初审", "SINGLE", users.first()),
                new FlowStep("跳过节点", "SINGLE", List.of(users.third().userId()),
                        new Condition("amount", "GT", "100")),
                step("复审", "SINGLE", users.second()));
        ApprovalService.Definition definition = approvalService.createDefinition(users.owner(), draft(steps), "create");
        approvalService.publish(users.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION", "publish");
        ApprovalService.Instance submitted = approvalService.submit(users.applicant(), definition.id(), "退回测试",
                Map.of("amount", "50", "reason", "测试"), "submit");

        UUID firstRoundTask = task(users.first(), 0).id();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.returnToPrevious(users.first(), firstRoundTask, "不能退回",
                        "RETURN_APPROVAL_TASK", "first-return")).getStatusCode().value()).isEqualTo(409);
        approvalService.decide(users.first(), firstRoundTask, "APPROVE", "初审通过", "first-approve");
        UUID reviewTask = task(users.second(), 2).id();

        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.returnToPrevious(users.third(), reviewTask, "越权",
                        "RETURN_APPROVAL_TASK", "wrong-return")).getStatusCode().value()).isEqualTo(404);
        ApprovalService.Instance returned = approvalService.returnToPrevious(users.second(), reviewTask, "资料需复核",
                "RETURN_APPROVAL_TASK", "return-request");
        assertThat(returned.currentStep()).isZero();
        assertThat(returned.traces()).filteredOn(trace -> "TASK_RETURNED".equals(trace.action())).singleElement()
                .satisfies(trace -> {
                    assertThat(trace.fromStep()).isEqualTo(2);
                    assertThat(trace.toStep()).isZero();
                    assertThat(trace.opinion()).isEqualTo("资料需复核");
                    assertThat(trace.deviceId()).isEqualTo(users.second().deviceId());
                    assertThat(trace.sessionId()).isEqualTo(users.second().sessionId());
                    assertThat(trace.requestId()).isEqualTo("return-request");
                });
        assertThat(jdbc.queryForObject("SELECT status FROM approval_tasks WHERE id = ?", String.class, reviewTask))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM approval_tasks WHERE id = ?", String.class, firstRoundTask))
                .isEqualTo("APPROVED");
        ApprovalService.Task secondRoundTask = task(users.first(), 0);
        assertThat(secondRoundTask.id()).isNotEqualTo(firstRoundTask);
        assertThat(jdbc.queryForObject("SELECT round_no FROM approval_tasks WHERE id = ?", Integer.class,
                secondRoundTask.id())).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM in_app_notifications WHERE user_id = ? "
                + "AND notification_type = 'APPROVAL_RETURNED'", Integer.class, users.first().userId())).isEqualTo(1);

        approvalService.decide(users.first(), secondRoundTask.id(), "APPROVE", "复核后通过", "second-approve");
        ApprovalService.Task repeatedReview = task(users.second(), 2);
        assertThat(repeatedReview.id()).isNotEqualTo(reviewTask);
        ApprovalService.Instance completed = approvalService.decide(users.second(), repeatedReview.id(), "APPROVE",
                "最终同意", "review-approve");
        assertThat(completed.status()).isEqualTo("APPROVED");
        assertThat(completed.tasks()).hasSize(4);
    }

    @Test
    void currentAssigneeCanAddCountersignerAndBothMustApprove() {
        Users users = users("approval-countersign");
        ApprovalService.Definition definition = approvalService.createDefinition(users.owner(),
                draft(List.of(step("审批", "SINGLE", users.first()))), "create");
        approvalService.publish(users.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION", "publish");
        ApprovalService.Instance submitted = approvalService.submit(users.applicant(), definition.id(), "加签测试",
                Map.of("amount", "40", "reason", "测试"), "submit");
        UUID sourceTask = task(users.first(), 0).id();

        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.countersign(users.second(), sourceTask, users.third().userId(), "越权", "wrong"))
                .getStatusCode().value()).isEqualTo(404);
        ResponseStatusException applicantError = assertThrows(ResponseStatusException.class,
                () -> approvalService.countersign(users.first(), sourceTask, users.applicant().userId(),
                        "申请人不能审批自己的申请", "applicant"));
        assertThat(applicantError.getStatusCode().value()).isEqualTo(400);
        assertThat(applicantError.getReason()).isEqualTo("不能将审批申请人加签为处理人");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM approval_tasks WHERE instance_id = ?",
                Integer.class, submitted.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM approval_task_countersigns WHERE instance_id = ?",
                Integer.class, submitted.id())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM in_app_notifications WHERE resource_id = ? "
                + "AND notification_type = 'APPROVAL_COUNTERSIGNED'", Integer.class, submitted.id())).isZero();
        ApprovalService.Instance countersigned = approvalService.countersign(users.first(), sourceTask,
                users.second().userId(), "需要财务共同确认", "countersign");
        assertThat(countersigned.traces()).filteredOn(trace -> "TASK_COUNTERSIGNED".equals(trace.action()))
                .singleElement().satisfies(trace -> {
                    assertThat(trace.opinion()).isEqualTo("需要财务共同确认");
                    assertThat(trace.deviceId()).isEqualTo(users.first().deviceId());
                    assertThat(trace.sessionId()).isEqualTo(users.first().sessionId());
                    assertThat(trace.requestId()).isEqualTo("countersign");
                });
        assertThat(task(users.first(), 0).mode()).isEqualTo("ALL");
        assertThat(task(users.second(), 0).mode()).isEqualTo("ALL");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM approval_task_countersigns WHERE source_task_id = ? "
                + "AND added_user_id = ?", Integer.class, sourceTask, users.second().userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM in_app_notifications WHERE user_id = ? "
                + "AND notification_type = 'APPROVAL_COUNTERSIGNED'", Integer.class, users.second().userId()))
                .isEqualTo(1);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.countersign(users.first(), sourceTask, users.second().userId(), "重复", "repeat"))
                .getStatusCode().value()).isEqualTo(409);

        assertThat(approvalService.decide(users.first(), sourceTask, "APPROVE", "本人同意", "source-approve")
                .status()).isEqualTo("PENDING");
        assertThat(approvalService.decide(users.second(), task(users.second(), 0).id(), "APPROVE", "加签人同意",
                "added-approve").status()).isEqualTo("APPROVED");
    }

    @Test
    void adminCanCopyBuiltInTemplatesAsEditableTenantDrafts() {
        Users users = users("approval-templates");
        assertThat(approvalService.templates(users.applicant())).extracting(ApprovalService.TemplateSummary::code)
                .containsExactly("LEAVE", "CLOCK_CORRECTION", "TRAVEL", "OVERTIME", "FILE_EXTERNAL");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.copyTemplate(users.applicant(), "LEAVE", "member-copy"))
                .getStatusCode().value()).isEqualTo(403);
        ApprovalService.Definition copied = approvalService.copyTemplate(users.owner(), "LEAVE", "copy-template");
        assertThat(copied.status()).isEqualTo("DRAFT");
        assertThat(copied.name()).isEqualTo("请假申请");
        assertThat(copied.fields()).extracting(ApprovalService.FormField::key)
                .containsExactly("leaveType", "startDate", "endDate", "duration", "reason");
        assertThat(copied.steps()).singleElement().satisfies(step -> {
            assertThat(step.mode()).isEqualTo("SINGLE");
            assertThat(step.approverUserIds()).containsExactly(users.owner().userId());
        });
        approvalService.updateDraft(users.owner(), copied.id(),
                new DefinitionDraft("部门请假", copied.description(), copied.fields(),
                        List.of(step("直属负责人", "SINGLE", users.first())), List.of()), "customize");
        ApprovalService.Definition published = approvalService.publish(users.owner(), copied.id(),
                "PUBLISH_APPROVAL_DEFINITION", "publish-copy");
        assertThat(published.currentVersion()).isEqualTo(1);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.copyTemplate(users.owner(), "UNKNOWN", "unknown"))
                .getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void sensitiveAttachmentGrantsOnlyPreviewToCurrentParticipants() {
        Users users = users("approval-attachment");
        Users foreign = users("approval-attachment-foreign");
        var uploaded = secureFileService.upload(users.applicant(),
                new MockMultipartFile("file", "病假证明.txt", "text/plain", "private proof".getBytes()), "upload");
        ApprovalService.Definition definition = approvalService.createDefinition(users.owner(),
                draft(List.of(step("审批", "SINGLE", users.first()))), "create");
        approvalService.publish(users.owner(), definition.id(), "PUBLISH_APPROVAL_DEFINITION", "publish");

        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.submit(users.applicant(), definition.id(), "跨租户附件",
                        Map.of("amount", "1", "reason", "病假"), List.of(UUID.randomUUID()), "bad-file"))
                .getStatusCode().value()).isEqualTo(404);
        ApprovalService.Instance submitted = approvalService.submit(users.applicant(), definition.id(), "病假申请",
                Map.of("amount", "1", "reason", "病假"), List.of(uploaded.id()), "submit-file");
        assertThat(submitted.attachments()).singleElement().satisfies(file -> {
            assertThat(file.fileId()).isEqualTo(uploaded.id());
            assertThat(file.permissions()).contains(Permission.VIEW_METADATA, Permission.PREVIEW);
        });
        assertThat(secureFileService.require(users.first(), uploaded.id(), Permission.PREVIEW).id())
                .isEqualTo(uploaded.id());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> secureFileService.require(users.first(), uploaded.id(), Permission.DOWNLOAD))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> secureFileService.require(users.owner(), uploaded.id(), Permission.VIEW_METADATA))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> secureFileService.require(users.second(), uploaded.id(), Permission.VIEW_METADATA))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> secureFileService.require(foreign.owner(), uploaded.id(), Permission.VIEW_METADATA))
                .getStatusCode().value()).isEqualTo(404);

        UUID sourceTask = task(users.first(), 0).id();
        approvalService.countersign(users.first(), sourceTask, users.second().userId(), "共同查看证明", "add");
        assertThat(secureFileService.require(users.second(), uploaded.id(), Permission.PREVIEW).id())
                .isEqualTo(uploaded.id());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> secureFileService.require(users.second(), uploaded.id(), Permission.FORWARD))
                .getStatusCode().value()).isEqualTo(404);
    }

    private ApprovalService.Task task(AuthPrincipal actor, int stepIndex) {
        return approvalService.tasks(actor).stream().filter(task -> task.stepIndex() == stepIndex).findFirst()
                .orElseThrow();
    }

    private void assertNotVisible(AuthPrincipal actor, UUID instanceId) {
        assertThat(assertThrows(ResponseStatusException.class,
                () -> approvalService.instance(actor, instanceId)).getStatusCode().value()).isEqualTo(404);
    }

    private DefinitionDraft draft(List<FlowStep> steps) {
        return draft(steps, List.of());
    }

    private DefinitionDraft draft(List<FlowStep> steps, List<UUID> watchers) {
        return new DefinitionDraft("通用审批", "审批流程测试",
                List.of(new FormField("amount", "金额", "NUMBER", true, List.of()),
                        new FormField("reason", "事由", "TEXT", true, List.of())),
                steps, watchers);
    }

    private FlowStep step(String name, String mode, AuthPrincipal approver) {
        return new FlowStep(name, mode, List.of(approver.userId()), null);
    }

    private Users users(String tenantCode) {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(tenantCode, tenantCode, "owner", "管理员",
                "strong-password-1", "bootstrap");
        AuthPrincipal owner = principal(bootstrap.tenantId(), bootstrap.userId(), "owner", "管理员", "TENANT_ADMIN");
        AuthPrincipal applicant = create(owner, "applicant", "申请人", "strong-password-2");
        AuthPrincipal first = create(owner, "first", "审批人甲", "strong-password-3");
        AuthPrincipal second = create(owner, "second", "审批人乙", "strong-password-4");
        AuthPrincipal third = create(owner, "third", "审批人丙", "strong-password-5");
        AuthPrincipal watcher = create(owner, "watcher", "抄送人", "strong-password-6");
        return new Users(withSession(owner), withSession(applicant), withSession(first), withSession(second),
                withSession(third), withSession(watcher));
    }

    private AuthPrincipal create(AuthPrincipal actor, String username, String displayName, String password) {
        IdentityService.UserResult user = identityService.createUser(actor, username, displayName, password, "create");
        return principal(actor.tenantId(), user.id(), user.username(), user.displayName(), user.role());
    }

    private AuthPrincipal principal(UUID tenantId, UUID userId, String username, String displayName, String role) {
        return new AuthPrincipal(tenantId, userId, username, displayName, role);
    }

    private AuthPrincipal withSession(AuthPrincipal actor) {
        UUID deviceId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        String deviceHash = tokenHash();
        jdbc.update("""
                INSERT INTO account_devices
                    (id, tenant_id, user_id, device_identifier_hash, display_name, platform, trust_status, risk_status)
                VALUES (?, ?, ?, ?, ?, 'WEB', 'TRUSTED', 'NORMAL')
                """, deviceId, actor.tenantId(), actor.userId(), deviceHash, actor.displayName() + "测试设备");
        jdbc.update("""
                INSERT INTO auth_sessions
                    (id, tenant_id, user_id, access_token_hash, refresh_token_hash, access_expires_at,
                     refresh_expires_at, device_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, sessionId, actor.tenantId(), actor.userId(), tokenHash(), tokenHash(),
                Timestamp.from(Instant.now().plusSeconds(3600)), Timestamp.from(Instant.now().plusSeconds(7200)),
                deviceId);
        return new AuthPrincipal(actor.tenantId(), actor.userId(), actor.username(), actor.displayName(), actor.role(),
                deviceId, sessionId);
    }

    private String tokenHash() {
        return UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
    }

    private record Users(AuthPrincipal owner, AuthPrincipal applicant, AuthPrincipal first, AuthPrincipal second,
            AuthPrincipal third, AuthPrincipal watcher) { }
}
