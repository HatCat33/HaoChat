package com.haochat.mobile.ui

import com.haochat.mobile.model.LoginPolicy

internal enum class LoginMethod(val label: String) {
    PASSWORD("密码"), EMAIL("邮箱"), PHONE("手机")
}

internal fun LoginPolicy?.forTenant(tenant: String) = this?.takeIf {
    tenant.isNotBlank() && it.tenantCode == tenant.trim()
}

internal fun LoginPolicy?.methodsFor(tenant: String): List<LoginMethod> {
    val active = forTenant(tenant) ?: return listOf(LoginMethod.PASSWORD)
    return buildList {
        if (active.passwordEnabled) add(LoginMethod.PASSWORD)
        if (active.emailCodeEnabled) add(LoginMethod.EMAIL)
        if (active.phoneCodeEnabled) add(LoginMethod.PHONE)
    }
}
