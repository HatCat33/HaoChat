package com.haochat.mobile.files

import com.haochat.mobile.MainUiState
import com.haochat.mobile.messaging.ForwardRecipient
import com.haochat.mobile.messaging.recipient
import com.haochat.mobile.model.SecureFile

internal fun MainUiState.validUploadTarget(target: SecureFile?): Boolean =
    session != null && fileLibraryOpen && selectedLibraryFile == target && fileWorkspace.canWrite &&
        if (target == null) fileLibraryStatus == "AVAILABLE" && !fileLibraryReturnToApproval
        else target.canUploadBinaryVersion()

internal fun MainUiState.validFileRecipient(file: SecureFile, recipient: ForwardRecipient): Boolean {
    if (session == null || !fileLibraryOpen || file != selectedLibraryFile || "FORWARD" !in file.permissions ||
        !recipient.available) return false
    return if (recipient.key.group) groups.any { it.id == recipient.key.id && it.recipient() == recipient }
    else conversations.any { it.id == recipient.key.id && it.recipient() == recipient }
}
