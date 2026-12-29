package xyz.robinjoon.notionblog.config

import homelab.admin.login.AdminSecurityProperties
import homelab.admin.login.CentralLoginProperties
import homelab.admin.login.testing.AdminClosedModeWarningContract

class AdminClosedModeWarningTest : AdminClosedModeWarningContract() {
    override fun startWith(properties: AdminSecurityProperties) {
        val config = AdminSecurityConfig(properties, CentralLoginProperties())
        config.adminUserDetailsService(config.adminPasswordEncoder())
    }
}
