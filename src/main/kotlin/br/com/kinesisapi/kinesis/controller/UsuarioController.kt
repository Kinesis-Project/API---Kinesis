package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.UsuarioRespostaDTO
import br.com.kinesisapi.kinesis.service.UsuarioService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import br.com.kinesisapi.kinesis.exception.EmailJaCadastradoException

@RestController
@RequestMapping("/api/usuarios")
class UsuarioController(
    private val usuarioService: UsuarioService
) {

    @GetMapping("/status")
    fun verificarStatus(): String {
        return "Controller de usuários funcionando!"
    }

    @GetMapping("/saudacao/{apelido}")
    fun saudar(@PathVariable apelido: String): String {
        return usuarioService.criarSaudacao(apelido)
    }

    // Ainda não é uma rota HTTP.
    // Precisamos proteger o acesso aos dados do usuário.
    fun prepararRespostaUsuario(
        id: String
    ): ResponseEntity<UsuarioRespostaDTO> {

        val usuario = usuarioService.buscarRespostaPorId(id)

        return if (usuario != null) {
            ResponseEntity.ok(usuario)
        } else {
            ResponseEntity.notFound().build()
        }
    }
}
