package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.PaginaResponse
import br.com.kinesisapi.kinesis.dto.PublicacaoResponse
import br.com.kinesisapi.kinesis.dto.TEXTO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.PerfilNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.service.PublicacaoService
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
 * Testes HTTP do controller (sem a cadeia de segurança, que é coberta em PublicacaoSecurityTest).
 * A identidade é simulada como o Spring Security a entrega: authentication.name = Firebase UID.
 */
class PublicacaoControllerTest {

    private val uidA = "firebase-uid-A"
    private val uidB = "firebase-uid-B"
    private val idMongoA = "6aec7b8f6fc8ea786e7c1b97"
    private val publicacaoId = "6aec7fdb6fc8ea786e7c1ba7"

    private val autenticacaoA = UsernamePasswordAuthenticationToken(uidA, null, emptyList())
    private val autenticacaoB = UsernamePasswordAuthenticationToken(uidB, null, emptyList())

    private lateinit var service: PublicacaoService
    private lateinit var mvc: MockMvc

    private val resposta = PublicacaoResponse(
        id = publicacaoId,
        texto = "Cada pequeno passo importa.",
        autor = "Esperanca27",
        apoios = 0,
        dataCriacao = Instant.parse("2026-11-05T00:00:00Z"),
        editado = false,
        minha = true,
        apoiadaPorMim = false,
    )

    @BeforeEach
    fun preparar() {
        service = mock(PublicacaoService::class.java)
        val mapper = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()
        mvc = MockMvcBuilders.standaloneSetup(PublicacaoController(service))
            .setControllerAdvice(PublicacaoExceptionHandler())
            .setMessageConverters(JacksonJsonHttpMessageConverter(mapper))
            .build()
    }

    @Test
    fun `POST cria publicacao com o autor autenticado e nao expoe dados pessoais`() {
        `when`(service.criar(uidA, "Cada pequeno passo importa.")).thenReturn(resposta)

        mvc.perform(
            post("/api/publicacoes").principal(autenticacaoA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"texto":"Cada pequeno passo importa.","usuarioId":"$idMongoA","apoios":999}""")
        )
            .andExpect(status().isCreated)
            .andExpect(header().string("Location", "/api/publicacoes/$publicacaoId"))
            .andExpect(jsonPath("$.autor").value("Esperanca27"))
            .andExpect(jsonPath("$.dataCriacao").value("2026-11-05T00:00:00Z"))
            .andExpect(jsonPath("$.usuarioId").doesNotExist())
            .andExpect(jsonPath("$.firebaseUid").doesNotExist())
            .andExpect(jsonPath("$.apoiadores").doesNotExist())
            .andExpect(jsonPath("$.email").doesNotExist())
            .andExpect(jsonPath("$.nome").doesNotExist())
            .andExpect(jsonPath("$.nascimento").doesNotExist())
    }

    @Test
    fun `header X-Usuario-Id e ignorado - a identidade vem sempre do token`() {
        // Usuário B envia o ID MongoDB de A no header antigo e tenta remover a publicação de A.
        doThrow(AcessoNegadoException("Somente o autor pode remover esta publicação."))
            .`when`(service).remover(uidB, publicacaoId)

        mvc.perform(
            delete("/api/publicacoes/$publicacaoId").principal(autenticacaoB).header("X-Usuario-Id", idMongoA)
        ).andExpect(status().isForbidden)

        // O service recebeu a identidade de B (do token), nunca o ID enviado no header.
        verify(service).remover(uidB, publicacaoId)
    }

    @Test
    fun `POST com texto vazio, ausente ou longo demais retorna 400`() {
        listOf("""{"texto":"   "}""", "{}", """{"texto":"${"a".repeat(TEXTO_MAX_CARACTERES + 1)}"}""").forEach { corpo ->
            mvc.perform(
                post("/api/publicacoes").principal(autenticacaoA)
                    .contentType(MediaType.APPLICATION_JSON).content(corpo)
            )
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"))
        }
        verifyNoInteractions(service)
    }

    @Test
    fun `POST com JSON malformado retorna 400 controlado`() {
        mvc.perform(
            post("/api/publicacoes").principal(autenticacaoA)
                .contentType(MediaType.APPLICATION_JSON).content("""{"texto": """)
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.erro").value("Corpo da requisição inválido."))
            .andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"))
    }

    @Test
    fun `conta Firebase sem perfil MongoDB recebe 404 PERFIL_NAO_ENCONTRADO`() {
        `when`(service.listarFeed(uidA, 0, 20)).thenThrow(PerfilNaoEncontradoException())

        mvc.perform(get("/api/publicacoes").principal(autenticacaoA))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.codigo").value("PERFIL_NAO_ENCONTRADO"))
    }

    @Test
    fun `GET feed repassa paginacao e identidade ao service`() {
        `when`(service.listarFeed(uidB, 2, 10)).thenReturn(PaginaResponse(listOf(resposta.copy(minha = false)), 2, 10, 21, 3))

        mvc.perform(get("/api/publicacoes").param("pagina", "2").param("tamanho", "10").principal(autenticacaoB))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.itens[0].minha").value(false))
            .andExpect(jsonPath("$.totalItens").value(21))
    }

    @Test
    fun `GET com parametro de pagina invalido retorna 400`() {
        mvc.perform(get("/api/publicacoes").param("pagina", "abc").principal(autenticacaoA))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"))
    }

    @Test
    fun `GET minhas usa a identidade autenticada`() {
        `when`(service.listarMinhas(uidA, 0, 20)).thenReturn(PaginaResponse(listOf(resposta), 0, 20, 1, 1))

        mvc.perform(get("/api/publicacoes/minhas").principal(autenticacaoA))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.itens[0].minha").value(true))
    }

    @Test
    fun `GET de publicacao inexistente ou com ID malformado retorna 404`() {
        `when`(service.buscarPorId(uidA, "id-malformado")).thenThrow(PublicacaoNaoEncontradaException())

        mvc.perform(get("/api/publicacoes/id-malformado").principal(autenticacaoA))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.codigo").value("PUBLICACAO_NAO_ENCONTRADA"))
    }

    @Test
    fun `POST apoio retorna publicacao atualizada`() {
        `when`(service.apoiar(uidA, publicacaoId)).thenReturn(resposta.copy(apoios = 1, apoiadaPorMim = true))

        mvc.perform(post("/api/publicacoes/$publicacaoId/apoios").principal(autenticacaoA))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.apoios").value(1))
            .andExpect(jsonPath("$.apoiadaPorMim").value(true))
    }

    @Test
    fun `PUT do autor edita e campos como status sao ignorados`() {
        `when`(service.editar(uidA, publicacaoId, "Texto revisado."))
            .thenReturn(resposta.copy(texto = "Texto revisado.", editado = true))

        mvc.perform(
            put("/api/publicacoes/$publicacaoId").principal(autenticacaoA)
                .contentType(MediaType.APPLICATION_JSON)
                // O usuário não escolhe o status: "oculta" no corpo é ignorado.
                .content("""{"texto":"Texto revisado.","status":"oculta"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.editado").value(true))
            .andExpect(jsonPath("$.status").doesNotExist())

        verify(service).editar(uidA, publicacaoId, "Texto revisado.")
    }

    @Test
    fun `PUT de publicacao alheia retorna 403 e texto invalido retorna 400`() {
        `when`(service.editar(uidB, publicacaoId, "hack"))
            .thenThrow(AcessoNegadoException("Somente o autor pode editar esta publicação."))

        mvc.perform(
            put("/api/publicacoes/$publicacaoId").principal(autenticacaoB).header("X-Usuario-Id", idMongoA)
                .contentType(MediaType.APPLICATION_JSON).content("""{"texto":"hack"}""")
        )
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.codigo").value("ACESSO_NEGADO"))

        mvc.perform(
            put("/api/publicacoes/$publicacaoId").principal(autenticacaoA)
                .contentType(MediaType.APPLICATION_JSON).content("""{"texto":"   "}""")
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `DELETE apoio retira o apoio do usuario autenticado`() {
        `when`(service.retirarApoio(uidA, publicacaoId)).thenReturn(resposta.copy(apoios = 0, apoiadaPorMim = false))

        mvc.perform(delete("/api/publicacoes/$publicacaoId/apoios").principal(autenticacaoA))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.apoiadaPorMim").value(false))

        verify(service).retirarApoio(uidA, publicacaoId)
    }

    @Test
    fun `DELETE do autor retorna 204`() {
        mvc.perform(delete("/api/publicacoes/$publicacaoId").principal(autenticacaoA))
            .andExpect(status().isNoContent)
        verify(service).remover(uidA, publicacaoId)
    }

    @Test
    fun `erro inesperado vira 500 generico sem detalhes internos`() {
        `when`(service.listarFeed(uidA, 0, 20)).thenThrow(IllegalStateException("detalhe-interno-ficticio"))

        val corpo = mvc.perform(get("/api/publicacoes").principal(autenticacaoA))
            .andExpect(status().isInternalServerError)
            .andExpect(jsonPath("$.codigo").value("ERRO_INTERNO"))
            .andReturn().response.contentAsString

        assert(!corpo.contains("detalhe-interno-ficticio"))
    }
}
