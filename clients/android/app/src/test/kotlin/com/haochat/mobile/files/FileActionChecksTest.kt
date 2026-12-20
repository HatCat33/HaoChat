package com.haochat.mobile.files

import com.haochat.mobile.MainUiState
import com.haochat.mobile.messaging.recipient
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.SecureFile
import com.haochat.mobile.model.Session
import org.junit.Test
import kotlin.test.*

class FileActionChecksTest {
    private val file = SecureFile("one", "项目.pdf", "application/pdf", 100, true,
        setOf("FORWARD", "EDIT_CONTENT", "CREATE_VERSION"))
    private val direct = Conversation("x", "p", "项目", 1, 0, null, null, false, false, "", "EXTERNAL", "供应商")
    private val group = GroupConversation("x", "项目", "MEMBER", 2, 1, 0, null, null, false, false, "")
    private val state = MainUiState(session = Session("tenant", "me", "", "MEMBER", "", "", "", ""),
        fileLibraryOpen = true, selectedLibraryFile = file, groups = listOf(group), conversations = listOf(direct))

    @Test fun ordinaryUploadOnlyFromActiveList() {
        val list = state.copy(selectedLibraryFile = null)
        assertTrue(list.validUploadTarget(null))
        assertFalse(list.copy(fileLibraryStatus = "DELETED").validUploadTarget(null))
        assertFalse(list.copy(fileLibraryOpen = false).validUploadTarget(null))
        assertFalse(list.copy(session = null).validUploadTarget(null))
        assertFalse(state.validUploadTarget(null))
    }

    @Test fun changedFileOrMissingVersionRightsRejectsWrite() {
        assertTrue(state.validUploadTarget(file))
        assertFalse(state.validUploadTarget(file.copy(currentVersion = 3)))
        for (permission in listOf("EDIT_CONTENT", "CREATE_VERSION")) {
            val limited = file.copy(permissions = setOf(permission))
            assertFalse(state.copy(selectedLibraryFile = limited).validUploadTarget(limited))
        }
    }

    @Test fun recipientMustRemainIdenticalAndVisible() {
        val target = direct.recipient()
        assertTrue(state.validFileRecipient(file, target))
        assertTrue(state.validFileRecipient(file, group.recipient()))
        for (changed in listOf(direct.copy(peerUserId = "other"), direct.copy(peerBlocked = true),
            direct.copy(peerExternalOrganization = "另一个组织"), direct.copy(peerMemberType = "INTERNAL"))) {
            assertFalse(state.copy(conversations = listOf(changed)).validFileRecipient(file, target))
        }
        assertFalse(state.copy(conversations = emptyList()).validFileRecipient(file, target))
        assertFalse(state.copy(groups = emptyList()).validFileRecipient(file, group.recipient()))
    }

    @Test fun previewNeverAuthorizesSending() {
        val restricted = file.copy(permissions = setOf("PREVIEW", "DOWNLOAD"))
        assertFalse(state.copy(selectedLibraryFile = restricted).validFileRecipient(restricted, direct.recipient()))
        assertFalse(state.copy(selectedLibraryFile = restricted).validFileRecipient(file, direct.recipient()))
        assertFalse(state.copy(fileLibraryOpen = false).validFileRecipient(file, group.recipient()))
    }
}
