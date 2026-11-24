
package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.model.Usuario
import br.com.kinesisapi.kinesis.model.Preferencias
import br.com.kinesisapi.kinesis.repository.UsuarioRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import java.util.Date
import java.util.Optional
import br.com.kinesisapi.kinesis.dto.UsuarioCadastroDTO
import br.com.kinesisapi.kinesis.exception.EmailJaCadastradoException
import kotlin.test.assertFailsWith

class UsuarioServiceTest {

    private val repository = Mockito.mock(
        UsuarioRepository::class.java
    )

    private val service = UsuarioService(repository)

    @Test
    fun retornarDTOquandousuarioexistir() {

        val usuario = Usuario(
            id = "123",
            nome = "Ana Silva",
            nascimento = Date(0),
            temaJornada = "Pornografia",
            tipoPerfil = "Usuario",
            apelido = "Ana",
            email = "ana@example.com",
            dataCadastro = "2026-12-09-00:04:52Z",
            preferencias = Preferencias(
                notificacoes = true,
                tema = "claro"
            )
        )

        Mockito.`when`(repository.findById("123"))
            .thenReturn(Optional.of(usuario))

        val resultado = service.buscarRespostaPorId("123")

        assertNotNull(resultado)
        assertEquals("123", resultado.id)
        assertEquals("Ana", resultado.apelido)
    }

    @Test
    fun usuarioNExiste() {

        Mockito.`when`(repository.findById("999"))
            .thenReturn(Optional.empty<Usuario>())

        val resultado = service.buscarRespostaPorId("999")

        assertNull(resultado)
    }

    @Test
    fun criarsaudacao() {

        val resultado = service.criarSaudacao("Ana")

        assertEquals(
            "Olá, Ana! Bem-vindo ao Kinesis!",
            resultado
        )
    }

    @Test
    fun cadastrarUsuarioComSucesso() {

        // Criamos dados fictícios de cadastro
        val dados = UsuarioCadastroDTO(
            nome = "Ana Silva",
            apelido = "Ana",
            email = "ana@example.com",
            nascimento = "2000-05-15",
            temaJornada = "alcool",
            tipoPerfil = "jornada_pessoal"
        )

        // MongoDB salva o usuário
        Mockito.`when`(
            repository.save(Mockito.any(Usuario::class.java))
        ).thenAnswer { chamada ->
            val usuario = chamada.getArgument<Usuario>(0)
            usuario.copy(id = "123")
        }

        // Chama a função
        val resultado = service.cadastrarUsuario(dados)

        // Confere a resposta
        assertEquals("123", resultado.id)
        assertEquals("Ana", resultado.apelido)
    }

    @Test
    fun rejeitaCadastroEmailRepetido() {

        val dados = UsuarioCadastroDTO(
            nome = "Ana Silva",
            apelido = "Ana",
            email = "ana@example.com",
            nascimento = "2000-05-15",
            temaJornada = "alcool",
            tipoPerfil = "jornada_pessoal"
        )

        val usuarioExistente = Usuario(
            id = "123",
            nome = "Ana Silva",
            nascimento = Date(0),
            temaJornada = "alcool",
            tipoPerfil = "jornada_pessoal",
            apelido = "Ana",
            email = "ana@example.com",
            dataCadastro = "2026-11-20T00:00:00Z",
            preferencias = Preferencias(
                notificacoes = true,
                tema = "claro"
            )
        )

        Mockito.`when`(
            repository.findByEmail("ana@example.com")
        ).thenReturn(usuarioExistente)

        val erro = assertFailsWith<EmailJaCadastradoException> {
            service.cadastrarUsuario(dados)
        }

        assertEquals(
            "Este e-mail já está cadastrado.",
            erro.message
        )
    }

}
