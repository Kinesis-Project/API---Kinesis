package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.PublicacaoResponse
import br.com.kinesisapi.kinesis.dto.TEXTO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.service.PublicacaoService
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant

@WebMvcTest(PublicacaoController::class)
class PublicacaoControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoBean
    private lateinit var service: PublicacaoService

    private val usuario = "6aec7b8f6fc8ea786e7c1b97"
    private val publicacaoId = "6aec7fdb6fc8ea786e7c1ba7"

    private val resposta = PublicacaoResponse(
        id = publicacaoId,
        texto = "Cada pequeno passo importa.",
        autor = "Esperanca27",
        apoios = 0,
        dataCriacao = Instant.parse("2026-11-05T00:00:00Z"),
        minha = true,
        apoiadaPorMim = false,
    )

    @Test
    fun `POST cria publicacao e retorna 201 sem dados pessoais do autor`() {
        `when`(service.criar(usuario, "Cada pequeno passo importa.")).thenReturn(resposta)

        mockMvc.perform(
            post("/api/publicacoes")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                // usuarioId e apoios no corpo devem ser ignorados
                .content("""{"texto":"Cada pequeno passo importa.","usuarioId":"000000000000000000000000","apoios":999}""")
        )
            .andExpect(status().isCreated)
            .andExpect(header().string("Location", "/api/publicacoes/$publicacaoId"))
            .andExpect(jsonPath("$.id").value(publicacaoId))
            .andExpect(jsonPath("$.autor").value("Esperanca27"))
            .andExpect(jsonPath("$.dataCriacao").value("2026-11-05T00:00:00Z"))
            .andExpect(jsonPath("$.usuarioId").doesNotExist())
            .andExpect(jsonPath("$.apoiadores").doesNotExist())
            .andExpect(jsonPath("$.email").doesNotExist())
            .andExpect(jsonPath("$.nome").doesNotExist())
    }

    @Test
    fun `POST com texto vazio retorna 400`() {
        mockMvc.perform(
            post("/api/publicacoes")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto":"   "}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.erro").value("O texto da publicação é obrigatório."))

        verifyNoInteractions(service)
    }

    @Test
    fun `POST sem campo texto retorna 400`() {
        mockMvc.perform(
            post("/api/publicacoes")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
        ).andExpect(status().isBadRequest)

        verifyNoInteractions(service)
    }

    @Test
    fun `POST com texto longo demais retorna 400`() {
        val longo = "a".repeat(TEXTO_MAX_CARACTERES + 1)
        mockMvc.perform(
            post("/api/publicacoes")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto":"$longo"}""")
        ).andExpect(status().isBadRequest)

        verifyNoInteractions(service)
    }

    @Test
    fun `POST com JSON malformado retorna 400`() {
        mockMvc.perform(
            post("/api/publicacoes")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto": """)
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.erro").value("Corpo da requisição inválido."))
    }

    @Test
    fun `requisicao sem usuario identificado retorna 401`() {
        `when`(service.listarFeed(null, 0, 20)).thenThrow(NaoAutenticadoException())

        mockMvc.perform(get("/api/publicacoes"))
            .andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.erro").value("Usuário não identificado."))
    }

    @Test
    fun `DELETE de publicacao de outro usuario retorna 403`() {
        doThrow(AcessoNegadoException("Somente o autor pode remover esta publicação."))
            .`when`(service).remover(usuario, publicacaoId)

        mockMvc.perform(
            delete("/api/publicacoes/$publicacaoId").header(PublicacaoController.HEADER_USUARIO, usuario)
        )
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.erro").value("Somente o autor pode remover esta publicação."))
    }

    @Test
    fun `DELETE do autor retorna 204`() {
        mockMvc.perform(
            delete("/api/publicacoes/$publicacaoId").header(PublicacaoController.HEADER_USUARIO, usuario)
        ).andExpect(status().isNoContent)
    }

    @Test
    fun `GET de publicacao inexistente retorna 404`() {
        `when`(service.buscarPorId(usuario, publicacaoId)).thenThrow(PublicacaoNaoEncontradaException())

        mockMvc.perform(
            get("/api/publicacoes/$publicacaoId").header(PublicacaoController.HEADER_USUARIO, usuario)
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.erro").value("Publicação não encontrada."))
    }

    @Test
    fun `GET com parametro de pagina invalido retorna 400`() {
        mockMvc.perform(
            get("/api/publicacoes").param("pagina", "abc").header(PublicacaoController.HEADER_USUARIO, usuario)
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `POST apoio retorna publicacao atualizada`() {
        `when`(service.apoiar(usuario, publicacaoId)).thenReturn(resposta.copy(apoios = 1, apoiadaPorMim = true))

        mockMvc.perform(
            post("/api/publicacoes/$publicacaoId/apoios").header(PublicacaoController.HEADER_USUARIO, usuario)
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.apoios").value(1))
            .andExpect(jsonPath("$.apoiadaPorMim").value(true))
    }
}
