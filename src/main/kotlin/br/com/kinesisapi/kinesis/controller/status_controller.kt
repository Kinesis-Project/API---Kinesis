package br.com.kinesisapi.kinesis.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class StatusController {

    @GetMapping("/api/status")
    fun verificarStatus(): Map<String, String> {
        return mapOf(
            "aplicacao" to "Kinesis",
            "status" to "Funcionando!",
            "mensagem" to "API Kinesis iniciada com sucesso!"
        )
    }
}
