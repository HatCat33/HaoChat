package com.haochat.group;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PollResultVisibilityTest {
    @Test
    void rulesDependOnParticipationAndClosureRatherThanManagementRole() {
        for (GroupService.PollResultVisibility rule : GroupService.PollResultVisibility.values()) {
            assertThat(rule.visible(false, true)).isTrue();
            assertThat(rule.visible(true, true)).isTrue();
        }
        assertThat(GroupService.PollResultVisibility.ALWAYS.visible(false, false)).isTrue();
        assertThat(GroupService.PollResultVisibility.AFTER_VOTE.visible(false, false)).isFalse();
        assertThat(GroupService.PollResultVisibility.AFTER_VOTE.visible(true, false)).isTrue();
        assertThat(GroupService.PollResultVisibility.AFTER_CLOSE.visible(true, false)).isFalse();
        assertThat(GroupService.PollResultVisibility.AFTER_CLOSE.visible(false, false)).isFalse();
    }
}
