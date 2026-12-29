package xyz.robinjoon.tosstrading.config

import homelab.admin.login.AdminSecurityProperties
import homelab.admin.login.CentralLoginProperties
import homelab.admin.login.testing.AdminClosedModeWarningContract

class AdminLoginClosedModeWarningTest : AdminClosedModeWarningContract() {
    override fun startWith(properties: AdminSecurityProperties) {
        val config = AdminSecurityConfig(properties, CentralLoginProperties())
        config.adminUserDetailsService(config.adminPasswordEncoder())
    }
}
