package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.COMENTARIO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.dto.ComentarioResponse
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ComentarioNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.service.ComentarioService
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant

@WebMvcTest(ComentarioController::class)
class ComentarioControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoBean
    private lateinit var service: ComentarioService

    private val usuario = "6b00ccf082815026dfc07e63"
    private val publicacaoId = "6aec7fdb6fc8ea786e7c1ba7"
    private val comentarioId = "6aec80846fc8ea786e7c1bad"

    private val resposta = ComentarioResponse(
        id = comentarioId,
        publicacaoId = publicacaoId,
        texto = "Que bom ver você dando esses passos!",
        autor = "Ana",
        dataCriacao = Instant.parse("2026-11-05T00:00:00Z"),
        editado = false,
        minha = true,
        podeRemover = true,
    )

    @Test
    fun `POST cria comentario e retorna 201 sem dados pessoais`() {
        `when`(service.criar(usuario, publicacaoId, "Que bom ver você dando esses passos!")).thenReturn(resposta)

        mockMvc.perform(
            post("/api/publicacoes/$publicacaoId/comentarios")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto":"Que bom ver você dando esses passos!","usuarioId":"000000000000000000000000"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(header().string("Location", "/api/comentarios/$comentarioId"))
            .andExpect(jsonPath("$.autor").value("Ana"))
            .andExpect(jsonPath("$.usuarioId").doesNotExist())
            .andExpect(jsonPath("$.email").doesNotExist())
            .andExpect(jsonPath("$.nome").doesNotExist())
    }

    @Test
    fun `POST em publicacao inexistente retorna 404`() {
        `when`(service.criar(usuario, publicacaoId, "Oi")).thenThrow(PublicacaoNaoEncontradaException())

        mockMvc.perform(
            post("/api/publicacoes/$publicacaoId/comentarios")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto":"Oi"}""")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.erro").value("Publicação não encontrada."))
    }

    @Test
    fun `POST com texto vazio ou longo demais retorna 400`() {
        listOf("""{"texto":"   "}""", """{"texto":"${"a".repeat(COMENTARIO_MAX_CARACTERES + 1)}"}""", "{}").forEach { corpo ->
            mockMvc.perform(
                post("/api/publicacoes/$publicacaoId/comentarios")
                    .header(PublicacaoController.HEADER_USUARIO, usuario)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(corpo)
            ).andExpect(status().isBadRequest)
        }
        verifyNoInteractions(service)
    }

    @Test
    fun `GET lista comentarios sem identificacao retorna 401`() {
        `when`(service.listar(null, publicacaoId, 0, 20)).thenThrow(NaoAutenticadoException())

        mockMvc.perform(get("/api/publicacoes/$publicacaoId/comentarios"))
            .andExpect(status().isUnauthorized)
    }

    @Test
    fun `PUT de comentario alheio retorna 403`() {
        `when`(service.editar(usuario, comentarioId, "Novo texto"))
            .thenThrow(AcessoNegadoException("Somente o autor pode editar este comentário."))

        mockMvc.perform(
            put("/api/comentarios/$comentarioId")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto":"Novo texto"}""")
        )
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.erro").value("Somente o autor pode editar este comentário."))
    }

    @Test
    fun `PUT do autor retorna 200 com comentario editado`() {
        `when`(service.editar(usuario, comentarioId, "Novo texto"))
            .thenReturn(resposta.copy(texto = "Novo texto", editado = true))

        mockMvc.perform(
            put("/api/comentarios/$comentarioId")
                .header(PublicacaoController.HEADER_USUARIO, usuario)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto":"Novo texto"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.editado").value(true))
    }

    @Test
    fun `DELETE de terceiro retorna 403`() {
        doThrow(AcessoNegadoException("Somente o autor do comentário ou da publicação pode removê-lo."))
            .`when`(service).remover(usuario, comentarioId)

        mockMvc.perform(delete("/api/comentarios/$comentarioId").header(PublicacaoController.HEADER_USUARIO, usuario))
            .andExpect(status().isForbidden)
    }

    @Test
    fun `DELETE de comentario inexistente retorna 404`() {
        doThrow(ComentarioNaoEncontradoException()).`when`(service).remover(usuario, comentarioId)

        mockMvc.perform(delete("/api/comentarios/$comentarioId").header(PublicacaoController.HEADER_USUARIO, usuario))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.erro").value("Comentário não encontrado."))
    }

    @Test
    fun `DELETE autorizado retorna 204`() {
        mockMvc.perform(delete("/api/comentarios/$comentarioId").header(PublicacaoController.HEADER_USUARIO, usuario))
            .andExpect(status().isNoContent)
    }
}
