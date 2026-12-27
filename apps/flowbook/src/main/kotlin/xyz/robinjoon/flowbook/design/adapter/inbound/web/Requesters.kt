package xyz.robinjoon.flowbook.design.adapter.inbound.web

import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.domain.SpaceId

/** 인증을 마친 요청자를 이 컨텍스트의 말로 옮긴다. */
internal fun CallerPrincipal.requester(): Requester =
    Requester(
        key = caller.connection?.let { "agent:$it" } ?: "human:${caller.login}",
        login = caller.login,
        client = caller.client,
        commenter = caller.permission != CallerPermission.READ,
        editor = caller.permission == CallerPermission.EDIT,
        spaces = caller.spaces?.map(::SpaceId)?.toSet(),
    )
