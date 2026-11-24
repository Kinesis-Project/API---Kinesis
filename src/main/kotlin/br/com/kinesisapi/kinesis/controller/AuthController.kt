package br.com.kinesisapi.kinesis.controller

import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class AuthController {

    @GetMapping("/api/auth/me")
    fun minhaIdentidade(
        authentication: Authentication
    ): Map<String, String> {

        return mapOf(
            "uid" to authentication.name
        )
    }
}
