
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
        val resultado = service.cadastrarUsuario(
            dados = dados,
            firebaseUid = "firebase-uid-teste"
        )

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
            service.cadastrarUsuario(
                dados = dados,
                firebaseUid = "firebase-uid-teste"
            )
        }

        assertEquals(
            "Este e-mail já está cadastrado.",
            erro.message
        )
    }

    @Test
    fun buscarPerfilPeloFirebaseUid() {

        val uid = "firebase-uid-teste"

        val usuario = Usuario(
            id = "123",
            nome = "Ana Silva",
            nascimento = Date(0),
            temaJornada = "alcool",
            tipoPerfil = "jornada_pessoal",
            apelido = "Ana",
            email = "ana@example.com",
            dataCadastro = "2026-11-24T00:00:00Z",
            preferencias = Preferencias(
                notificacoes = true,
                tema = "claro"
            ),
            firebaseUid = uid
        )

        Mockito.`when`(
            repository.findByFirebaseUid(uid)
        ).thenReturn(usuario)

        val resultado = service.buscarMeuPerfil(uid)

        assertNotNull(resultado)
        assertEquals("123", resultado.id)
        assertEquals("Ana", resultado.apelido)

        Mockito.verify(repository).findByFirebaseUid(uid)
    }

    @Test
    fun naoRetornarPerfilParaFirebaseUidDesconhecido() {

        val uid = "firebase-uid-desconhecido"

        Mockito.`when`(
            repository.findByFirebaseUid(uid)
        ).thenReturn(null)

        val resultado = service.buscarMeuPerfil(uid)

        assertNull(resultado)
    }

    @Test
    fun naoPermitirCadastroSemFirebaseUid() {

        val dados = UsuarioCadastroDTO(
            nome = "Ana Silva",
            apelido = "Ana",
            email = "ana@example.com",
            nascimento = "2000-05-15",
            temaJornada = "alcool",
            tipoPerfil = "jornada_pessoal"
        )

        val erro = assertFailsWith<IllegalArgumentException> {
            service.cadastrarUsuario(
                dados = dados,
                firebaseUid = ""
            )
        }

        assertEquals(
            "O Firebase UID é obrigatório.",
            erro.message
        )

        Mockito.verifyNoInteractions(repository)
    }

    @Test
    fun cadastrarUsuarioComTemaAmbosPreservaUidETemaNoMongo() {
        val dados = UsuarioCadastroDTO(
            nome = "Pessoa fictícia",
            apelido = "Teste",
            email = "ambos@example.com",
            nascimento = "2000-05-15",
            temaJornada = "ambos",
            tipoPerfil = "jornada_pessoal"
        )
        lateinit var enviadoAoMongo: Usuario
        Mockito.`when`(repository.save(Mockito.any(Usuario::class.java))).thenAnswer { chamada ->
            enviadoAoMongo = chamada.getArgument<Usuario>(0)
            enviadoAoMongo.copy(id = "perfil-ficticio")
        }

        val resultado = service.cadastrarUsuario(dados, "firebase-uid-ficticio")

        assertEquals("perfil-ficticio", resultado.id)
        assertEquals("Teste", resultado.apelido)
        assertEquals("ambos", enviadoAoMongo.temaJornada)
        assertEquals("firebase-uid-ficticio", enviadoAoMongo.firebaseUid)
        Mockito.verify(repository).save(enviadoAoMongo)
    }

    @Test
    fun cadastroContinuaRejeitandoTemaForaDoContratoSemSalvar() {
        val dados = UsuarioCadastroDTO(
            nome = "Pessoa fictícia",
            apelido = "Teste",
            email = "invalido@example.com",
            nascimento = "2000-05-15",
            temaJornada = "tema-inexistente",
            tipoPerfil = "jornada_pessoal"
        )

        val erro = assertFailsWith<IllegalArgumentException> {
            service.cadastrarUsuario(dados, "firebase-uid-ficticio")
        }

        assertEquals("Tema da jornada inválido.", erro.message)
        Mockito.verify(repository, Mockito.never()).save(Mockito.any(Usuario::class.java))
    }
}
