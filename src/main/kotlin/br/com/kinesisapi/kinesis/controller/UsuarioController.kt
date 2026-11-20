package br.com.kinesisapi.kinesis.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import br.com.kinesisapi.kinesis.service.usuarioService

@RestController
@RequestMapping("/api/usuarios")
class UsuarioController(
    private val usuarioService: usuarioService
) {

    @GetMapping("/status")
    fun verificarStatus(): String {
        return "Controller de usuários do Kinesis funcionando!"
    }

    @GetMapping("/{id}")
    fun buscarUsuario(@PathVariable id: String): String {
        return "Você solicitou o usuário de ID: $id"
    }

    @GetMapping("/saudacao/{apelido}")
    fun saudar(@PathVariable apelido: String): String {
        return usuarioService.criarSaudacao(apelido)
    }
}