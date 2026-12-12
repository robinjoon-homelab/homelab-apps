package xyz.robinjoon.notionblog.config

import homelab.admin.login.testing.AdminLoginContract
import homelab.admin.login.testing.LoginClockConfig
import homelab.admin.login.testing.LoginTestClock
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig
import org.springframework.web.context.WebApplicationContext
import java.time.Duration

@SpringJUnitWebConfig(AdminSecurityProbeConfig::class, LoginClockConfig::class)
class AdminLoginLockTest
    @Autowired
    constructor(
        context: WebApplicationContext,
        clock: LoginTestClock,
    ) : AdminLoginContract(
            securedMockMvc(context),
            clock,
            loginPath = "/admin/login",
            successPath = "/admin",
            maxFailures = 5,
            lockDuration = Duration.ofMinutes(10),
        )
