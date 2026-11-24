package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.UsuarioRespostaDTO
import br.com.kinesisapi.kinesis.service.UsuarioService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import br.com.kinesisapi.kinesis.exception.EmailJaCadastradoException
import org.springframework.security.core.Authentication
import br.com.kinesisapi.kinesis.dto.UsuarioCadastroDTO
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody

@RestController
@RequestMapping("/api/usuarios")
class UsuarioController(
    private val usuarioService: UsuarioService,
    private val firebaseAuth: FirebaseAuth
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

    @GetMapping("/me")
    fun meuPerfil(
        authentication: Authentication
    ): ResponseEntity<UsuarioRespostaDTO> {

        val firebaseUid = authentication.name

        val usuario = usuarioService.buscarMeuPerfil(firebaseUid)

        return if (usuario != null) {
            ResponseEntity.ok(usuario)
        } else {
            ResponseEntity.notFound().build()
        }
    }

    @PostMapping("/me")
    fun cadastrarMeuPerfil(
        authentication: Authentication,
        @RequestBody dados: UsuarioCadastroDTO
    ): ResponseEntity<Any> {

        // UID obtido do token Firebase validado
        val uid = authentication.name

        // Consulta a conta no Firebase
        val conta = try {
            firebaseAuth.getUser(uid)
        } catch (erro: FirebaseAuthException) {
            return ResponseEntity
                .status(HttpStatus.UNAUTHORIZED)
                .body(mapOf("erro" to "Identidade inválida."))
        }

        // Exige um email confirmado
        if (!conta.isEmailVerified) {
            return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(mapOf("erro" to "Confirme seu e-mail primeiro."))
        }

        val emailFirebase = conta.email
            ?: return ResponseEntity
                .badRequest()
                .body(mapOf("erro" to "Conta sem e-mail."))

        // Impede que o mesmo UID cadastre outro perfil
        if (usuarioService.buscarMeuPerfil(uid) != null) {
            return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(mapOf("erro" to "Perfil já cadastrado."))
        }

        return try {

            // Ignora o email enviado pelo cliente
            val dadosSeguros = dados.copy(email = emailFirebase)

            val usuario = usuarioService.cadastrarUsuario(
                dados = dadosSeguros,
                firebaseUid = uid
            )

            ResponseEntity
                .status(HttpStatus.CREATED)
                .body(usuario)

        } catch (erro: EmailJaCadastradoException) {
            ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(mapOf("erro" to "E-mail já cadastrado."))

        } catch (erro: DuplicateKeyException) {
            ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(mapOf("erro" to "Perfil ou e-mail já cadastrado."))

        } catch (erro: IllegalArgumentException) {
            ResponseEntity
                .badRequest()
                .body(mapOf("erro" to (erro.message ?: "Dados inválidos.")))
        }
    }

}
