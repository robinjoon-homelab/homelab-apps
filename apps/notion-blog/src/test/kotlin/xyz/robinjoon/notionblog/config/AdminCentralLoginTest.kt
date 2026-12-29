package xyz.robinjoon.notionblog.config

import homelab.admin.login.testing.CentralLoginContract
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig
import org.springframework.web.context.WebApplicationContext

@SpringJUnitWebConfig(AdminSecurityProbeConfig::class)
class AdminCentralLoginTest
    @Autowired
    constructor(
        context: WebApplicationContext,
    ) : CentralLoginContract(
            securedMockMvc(context),
            loginPath = "/admin/login",
            entryPath = "/admin/oauth2/authorization/sms",
            callbackPath = "/admin/login/oauth2/code/sms",
            protectedPath = "/admin/probe",
        )
