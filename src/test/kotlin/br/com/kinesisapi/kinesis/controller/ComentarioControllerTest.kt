package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.COMENTARIO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.dto.ComentarioResponse
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ComentarioNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.PerfilNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.service.ComentarioService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.http.MediaType
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.time.Instant

/**
 * Testes HTTP do controller (a cadeia de segurança é coberta em ComentarioSecurityTest).
 * A identidade é simulada como o Spring Security a entrega: authentication.name = Firebase UID.
 */
class ComentarioControllerTest {

    private val uidA = "firebase-uid-A"
    private val uidB = "firebase-uid-B"
    private val idMongoA = "6b00ccf082815026dfc07e63"
    private val publicacaoId = "6aec7fdb6fc8ea786e7c1ba7"
    private val comentarioId = "6aec80846fc8ea786e7c1bad"

    private val autenticacaoA = UsernamePasswordAuthenticationToken(uidA, null, emptyList())
    private val autenticacaoB = UsernamePasswordAuthenticationToken(uidB, null, emptyList())

    private lateinit var service: ComentarioService
    private lateinit var mvc: MockMvc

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

    @BeforeEach
    fun preparar() {
        service = mock(ComentarioService::class.java)
        val mapper = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()
        mvc = MockMvcBuilders.standaloneSetup(ComentarioController(service))
            .setControllerAdvice(PublicacaoExceptionHandler())
            .setMessageConverters(JacksonJsonHttpMessageConverter(mapper))
            .build()
    }

    @Test
    fun `POST cria comentario com o autor autenticado e sem dados pessoais`() {
        `when`(service.criar(uidA, publicacaoId, "Que bom ver você dando esses passos!")).thenReturn(resposta)

        mvc.perform(
            post("/api/publicacoes/$publicacaoId/comentarios").principal(autenticacaoA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto":"Que bom ver você dando esses passos!","usuarioId":"$idMongoA"}""")
        )
            .andExpect(status().isCreated)
            .andExpect(header().string("Location", "/api/comentarios/$comentarioId"))
            .andExpect(jsonPath("$.autor").value("Ana"))
            .andExpect(jsonPath("$.usuarioId").doesNotExist())
            .andExpect(jsonPath("$.firebaseUid").doesNotExist())
            .andExpect(jsonPath("$.email").doesNotExist())
            .andExpect(jsonPath("$.nome").doesNotExist())
    }

    @Test
    fun `POST em publicacao inexistente retorna 404`() {
        `when`(service.criar(uidA, publicacaoId, "Oi")).thenThrow(PublicacaoNaoEncontradaException())

        mvc.perform(
            post("/api/publicacoes/$publicacaoId/comentarios").principal(autenticacaoA)
                .contentType(MediaType.APPLICATION_JSON).content("""{"texto":"Oi"}""")
        )
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.codigo").value("PUBLICACAO_NAO_ENCONTRADA"))
    }

    @Test
    fun `POST com texto vazio, ausente ou longo demais retorna 400`() {
        listOf("""{"texto":"   "}""", "{}", """{"texto":"${"a".repeat(COMENTARIO_MAX_CARACTERES + 1)}"}""").forEach { corpo ->
            mvc.perform(
                post("/api/publicacoes/$publicacaoId/comentarios").principal(autenticacaoA)
                    .contentType(MediaType.APPLICATION_JSON).content(corpo)
            )
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"))
        }
        verifyNoInteractions(service)
    }

    @Test
    fun `conta Firebase sem perfil recebe 404 PERFIL_NAO_ENCONTRADO`() {
        `when`(service.listar(uidA, publicacaoId, 0, 20)).thenThrow(PerfilNaoEncontradoException())

        mvc.perform(get("/api/publicacoes/$publicacaoId/comentarios").principal(autenticacaoA))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.codigo").value("PERFIL_NAO_ENCONTRADO"))
    }

    @Test
    fun `PUT de comentario alheio retorna 403 mesmo forjando X-Usuario-Id`() {
        `when`(service.editar(uidB, comentarioId, "Novo texto"))
            .thenThrow(AcessoNegadoException("Somente o autor pode editar este comentário."))

        mvc.perform(
            put("/api/comentarios/$comentarioId").principal(autenticacaoB).header("X-Usuario-Id", idMongoA)
                .contentType(MediaType.APPLICATION_JSON).content("""{"texto":"Novo texto"}""")
        )
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.codigo").value("ACESSO_NEGADO"))

        verify(service).editar(uidB, comentarioId, "Novo texto")
    }

    @Test
    fun `PUT do autor retorna 200 com comentario editado`() {
        `when`(service.editar(uidA, comentarioId, "Novo texto"))
            .thenReturn(resposta.copy(texto = "Novo texto", editado = true))

        mvc.perform(
            put("/api/comentarios/$comentarioId").principal(autenticacaoA)
                .contentType(MediaType.APPLICATION_JSON).content("""{"texto":"Novo texto"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.editado").value(true))
    }

    @Test
    fun `DELETE de terceiro retorna 403`() {
        doThrow(AcessoNegadoException("Somente o autor do comentário ou da publicação pode removê-lo."))
            .`when`(service).remover(uidB, comentarioId)

        mvc.perform(delete("/api/comentarios/$comentarioId").principal(autenticacaoB))
            .andExpect(status().isForbidden)
    }

    @Test
    fun `DELETE de comentario inexistente retorna 404`() {
        doThrow(ComentarioNaoEncontradoException()).`when`(service).remover(uidA, comentarioId)

        mvc.perform(delete("/api/comentarios/$comentarioId").principal(autenticacaoA))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.codigo").value("COMENTARIO_NAO_ENCONTRADO"))
    }

    @Test
    fun `DELETE autorizado retorna 204`() {
        mvc.perform(delete("/api/comentarios/$comentarioId").principal(autenticacaoA))
            .andExpect(status().isNoContent)
        verify(service).remover(uidA, comentarioId)
    }
}
