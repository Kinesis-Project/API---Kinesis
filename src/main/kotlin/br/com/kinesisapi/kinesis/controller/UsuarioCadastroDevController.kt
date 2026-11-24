package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.UsuarioCadastroDTO
import br.com.kinesisapi.kinesis.exception.EmailJaCadastradoException
import br.com.kinesisapi.kinesis.service.UsuarioService
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import org.springframework.dao.DuplicateKeyException

@RestController
@Profile("dev")
@RequestMapping("/api/dev/usuarios")
class UsuarioCadastroDevController(
    private val usuarioService: UsuarioService
) {

    @PostMapping
    fun cadastrarUsuario(
        @RequestBody dados: UsuarioCadastroDTO
    ): ResponseEntity<Any> {

        return try {

            val usuario = usuarioService.cadastrarUsuario(dados)

            ResponseEntity
                .status(HttpStatus.CREATED)
                .body(usuario)

        } catch (erro: EmailJaCadastradoException) {

            ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(
                    mapOf("erro" to erro.message)
                )
        } catch (erro: DuplicateKeyException) {

            ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(
                    mapOf(
                        "erro" to "Este e-mail já está cadastrado."
                    )
                )
        } catch (erro: IllegalArgumentException) {

            ResponseEntity
                .badRequest()
                .body(
                    mapOf("erro" to (erro.message ?: "Dados inválidos."))
                )

        }
    }
}