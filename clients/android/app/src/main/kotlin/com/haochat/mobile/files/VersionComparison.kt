package com.haochat.mobile.files

import com.haochat.mobile.model.FileVersion
import com.haochat.mobile.model.SecureFile
import java.math.BigInteger

internal enum class VersionContentMatch { SAME, DIFFERENT, UNKNOWN }

internal data class VersionComparison(val before: FileVersion, val after: FileVersion) {
    val contentMatch: VersionContentMatch
        get() {
            val first = before.sha256.takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) } ?: return VersionContentMatch.UNKNOWN
            val second = after.sha256.takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) } ?: return VersionContentMatch.UNKNOWN
            return if (first.equals(second, ignoreCase = true)) VersionContentMatch.SAME else VersionContentMatch.DIFFERENT
        }
    val byteDifference: BigInteger get() = BigInteger.valueOf(after.sizeBytes).subtract(BigInteger.valueOf(before.sizeBytes))
}

internal fun defaultVersionPair(file: SecureFile, versions: List<FileVersion>): Pair<Int, Int>? {
    if (!file.canReadVersions()) return null
    val distinct = versions.distinctBy { it.versionNo }.sortedByDescending { it.versionNo }
    if (distinct.size < 2) return null
    val current = distinct.firstOrNull { it.versionNo == file.currentVersion } ?: distinct.first()
    val previous = distinct.firstOrNull { it.versionNo < current.versionNo } ?: distinct.first { it.versionNo != current.versionNo }
    return previous.versionNo to current.versionNo
}

internal fun compareVersions(file: SecureFile, versions: List<FileVersion>, before: Int, after: Int): VersionComparison? {
    if (!file.canReadVersions() || before == after) return null
    val left = versions.firstOrNull { it.versionNo == before } ?: return null
    val right = versions.firstOrNull { it.versionNo == after } ?: return null
    return VersionComparison(left, right)
}
