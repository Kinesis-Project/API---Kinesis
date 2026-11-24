
package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.UsuarioCadastroDTO
import br.com.kinesisapi.kinesis.service.UsuarioService
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpStatus
import kotlin.test.assertEquals

class UsuarioCadastroDevControllerTest {

    @Test
    fun deveRetornar409QuandoMongoDBDetectaEmailDuplicado() {

        // Criamos um Service simulado
        val service = Mockito.mock(UsuarioService::class.java)

        // Criamos o Controller que queremos testar
        val controller = UsuarioCadastroDevController(service)

        val dados = UsuarioCadastroDTO(
            nome = "Ana Silva",
            apelido = "Ana",
            email = "ana@example.com",
            nascimento = "2000-05-15",
            temaJornada = "alcool",
            tipoPerfil = "jornada_pessoal"
        )

        // Simula o MongoDB recusando um e-mail duplicado
        Mockito.`when`(
            service.cadastrarUsuario(dados)
        ).thenThrow(
            DuplicateKeyException("E11000 duplicate key error")
        )

        // Executa o cadastro
        val resposta = controller.cadastrarUsuario(dados)

        // Verifica o código HTTP
        assertEquals(
            HttpStatus.CONFLICT,
            resposta.statusCode
        )

        // Verifica a mensagem retornada
        val corpo = resposta.body as Map<*, *>

        assertEquals(
            "Este e-mail já está cadastrado.",
            corpo["erro"]
        )
    }
}
