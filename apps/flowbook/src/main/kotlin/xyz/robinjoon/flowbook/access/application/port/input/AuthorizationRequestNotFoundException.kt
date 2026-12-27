package xyz.robinjoon.flowbook.access.application.port.input

class AuthorizationRequestNotFoundException : RuntimeException("the authorization request is unknown, expired, or already decided")
