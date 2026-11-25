
package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.UsuarioRespostaDTO
import br.com.kinesisapi.kinesis.service.UsuarioService
import com.google.firebase.auth.FirebaseAuth
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UsuarioControllerTest {

    private val service = Mockito.mock(
        UsuarioService::class.java
    )

    private val firebaseAuth = Mockito.mock(
        FirebaseAuth::class.java
    )

    private val controller = UsuarioController(
        service,
        firebaseAuth
    )

    @Test
    fun deveRetornarPerfilDoUsuarioAutenticado() {

        val autenticacaoA = UsernamePasswordAuthenticationToken(
            "firebase-uid-A",
            null,
            emptyList()
        )

        val perfilA = UsuarioRespostaDTO(
            id = "mongo-id-A",
            apelido = "Ana"
        )

        Mockito.`when`(
            service.buscarMeuPerfil("firebase-uid-A")
        ).thenReturn(perfilA)

        val resposta = controller.meuPerfil(autenticacaoA)

        assertEquals(HttpStatus.OK, resposta.statusCode)
        assertEquals("mongo-id-A", resposta.body?.id)
        assertEquals("Ana", resposta.body?.apelido)

        Mockito.verify(service).buscarMeuPerfil("firebase-uid-A")
    }

    @Test
    fun naoDeveRetornarPerfilDeOutroUsuario() {

        val autenticacaoB = UsernamePasswordAuthenticationToken(
            "firebase-uid-B",
            null,
            emptyList()
        )

        Mockito.`when`(
            service.buscarMeuPerfil("firebase-uid-B")
        ).thenReturn(null)

        val resposta = controller.meuPerfil(autenticacaoB)

        assertEquals(
            HttpStatus.NOT_FOUND,
            resposta.statusCode
        )

        assertNull(resposta.body)

        Mockito.verify(service).buscarMeuPerfil("firebase-uid-B")
        Mockito.verify(service, Mockito.never())
            .buscarMeuPerfil("firebase-uid-A")
    }
}
