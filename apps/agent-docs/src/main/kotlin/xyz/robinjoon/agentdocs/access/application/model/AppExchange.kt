package xyz.robinjoon.agentdocs.access.application.model

class AppExchange(
    val issuer: String,
    val redirectUri: String,
    val state: String,
    val code: String,
    val verifier: String,
)
