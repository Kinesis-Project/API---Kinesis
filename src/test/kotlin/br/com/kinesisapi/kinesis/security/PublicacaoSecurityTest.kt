package br.com.kinesisapi.kinesis.security

import br.com.kinesisapi.kinesis.controller.PublicacaoController
import br.com.kinesisapi.kinesis.controller.PublicacaoExceptionHandler
import br.com.kinesisapi.kinesis.dto.PublicacaoResponse
import br.com.kinesisapi.kinesis.service.PublicacaoService
import com.google.firebase.auth.FirebaseAuthException
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.web.MockServletContext
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.web.FilterChainProxy
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Integração com a cadeia de segurança REAL (SecurityConfig + FirebaseAuthenticationFilter).
 * Só o FirebaseTokenService (rede/Google) e o PublicacaoService são simulados.
 */
class PublicacaoSecurityTest {

    private lateinit var context: AnnotationConfigWebApplicationContext
    private lateinit var mvc: MockMvc
    private lateinit var tokenService: FirebaseTokenService
    private lateinit var service: PublicacaoService

    private val publicacaoId = "6aec7fdb6fc8ea786e7c1ba7"
    private val idMongoA = "6aec7b8f6fc8ea786e7c1b97"

    private val rotas = listOf(
        HttpMethod.POST to "/api/publicacoes",
        HttpMethod.GET to "/api/publicacoes",
        HttpMethod.GET to "/api/publicacoes/minhas",
        HttpMethod.GET to "/api/publicacoes/$publicacaoId",
        HttpMethod.POST to "/api/publicacoes/$publicacaoId/apoios",
        HttpMethod.DELETE to "/api/publicacoes/$publicacaoId/apoios",
        HttpMethod.PUT to "/api/publicacoes/$publicacaoId",
        HttpMethod.DELETE to "/api/publicacoes/$publicacaoId",
    )

    @BeforeEach
    fun preparar() {
        context = AnnotationConfigWebApplicationContext()
        context.servletContext = MockServletContext()
        context.register(TestConfiguration::class.java, SecurityConfig::class.java)
        context.refresh()
        tokenService = context.getBean(FirebaseTokenService::class.java)
        service = context.getBean(PublicacaoService::class.java)
        mvc = MockMvcBuilders.webAppContextSetup(context)
            .addFilters<DefaultMockMvcBuilder>(context.getBean(FilterChainProxy::class.java))
            .build()

        Mockito.`when`(tokenService.verificarEObterUid("token-a")).thenReturn("firebase-uid-A")
        Mockito.`when`(tokenService.verificarEObterUid("token-b")).thenReturn("firebase-uid-B")
    }

    @AfterEach
    fun encerrar() {
        context.close()
    }

    private fun chamar(metodo: HttpMethod, rota: String, token: String? = null, vararg headers: Pair<String, String>) =
        mvc.perform(
            request(metodo, rota).apply {
                if (token != null) header("Authorization", token)
                headers.forEach { (nome, valor) -> header(nome, valor) }
                if ((metodo == HttpMethod.POST && rota == "/api/publicacoes") || metodo == HttpMethod.PUT) {
                    contentType(MediaType.APPLICATION_JSON).content("""{"texto":"Oi"}""")
                }
            }
        ).andReturn().response

    @Test
    fun `sem token todas as rotas retornam 401 e o service nao e chamado`() {
        rotas.forEach { (metodo, rota) ->
            assertEquals(401, chamar(metodo, rota).status, "$metodo $rota")
        }
        Mockito.verifyNoInteractions(service, tokenService)
    }

    @Test
    fun `apenas X-Usuario-Id sem token nao autentica ninguem`() {
        rotas.forEach { (metodo, rota) ->
            assertEquals(401, chamar(metodo, rota, null, "X-Usuario-Id" to idMongoA).status, "$metodo $rota")
        }
        Mockito.verifyNoInteractions(service)
    }

    @Test
    fun `cabecalho Authorization malformado retorna 401`() {
        listOf("Basic ficticio", "Bearer ", "token-a").forEach { cabecalho ->
            assertEquals(401, chamar(HttpMethod.GET, "/api/publicacoes", cabecalho).status, cabecalho)
        }
        Mockito.verifyNoInteractions(service)
    }

    @Test
    fun `token invalido ou expirado retorna 401 sem expor detalhes`() {
        val expirado = Mockito.mock(FirebaseAuthException::class.java)
        Mockito.`when`(tokenService.verificarEObterUid("token-expirado")).thenAnswer { throw expirado }
        Mockito.`when`(tokenService.verificarEObterUid("token-adulterado"))
            .thenThrow(IllegalArgumentException("detalhe-interno-ficticio"))

        listOf("token-expirado", "token-adulterado").forEach { token ->
            val resposta = chamar(HttpMethod.GET, "/api/publicacoes", "Bearer $token")
            assertEquals(401, resposta.status, token)
            assertFalse(resposta.contentAsString.contains("detalhe-interno-ficticio"))
        }
        Mockito.verifyNoInteractions(service)
    }

    @Test
    fun `token valido libera todas as rotas e entrega o Firebase UID ao service`() {
        Mockito.`when`(service.criar("firebase-uid-A", "Oi")).thenReturn(
            PublicacaoResponse(publicacaoId, "Oi", "Ana", 0, Instant.EPOCH, editado = false, minha = true, apoiadaPorMim = false)
        )
        rotas.forEach { (metodo, rota) ->
            val status = chamar(metodo, rota, "Bearer token-a").status
            assert(status in 200..299) { "$metodo $rota retornou $status" }
        }
        Mockito.verify(service).criar("firebase-uid-A", "Oi")
        Mockito.verify(service).listarFeed("firebase-uid-A", 0, 20)
        Mockito.verify(service).listarMinhas("firebase-uid-A", 0, 20)
        Mockito.verify(service).buscarPorId("firebase-uid-A", publicacaoId)
        Mockito.verify(service).apoiar("firebase-uid-A", publicacaoId)
        Mockito.verify(service).remover("firebase-uid-A", publicacaoId)
        Mockito.verify(service).editar("firebase-uid-A", publicacaoId, "Oi")
        Mockito.verify(service).retirarApoio("firebase-uid-A", publicacaoId)
    }

    @Test
    fun `usuario B nao consegue agir como A usando X-Usuario-Id`() {
        chamar(HttpMethod.DELETE, "/api/publicacoes/$publicacaoId", "Bearer token-b", "X-Usuario-Id" to idMongoA)
        chamar(HttpMethod.POST, "/api/publicacoes/$publicacaoId/apoios", "Bearer token-b", "X-Usuario-Id" to idMongoA)

        Mockito.verify(service).remover("firebase-uid-B", publicacaoId)
        Mockito.verify(service).apoiar("firebase-uid-B", publicacaoId)
        chamar(HttpMethod.PUT, "/api/publicacoes/$publicacaoId", "Bearer token-b", "X-Usuario-Id" to idMongoA)
        Mockito.verify(service).editar("firebase-uid-B", publicacaoId, "Oi")
        Mockito.verify(service, Mockito.never()).remover("firebase-uid-A", publicacaoId)
    }

    @Test
    fun `regras existentes de usuarios e rotas nao liberadas continuam iguais`() {
        assertEquals(401, chamar(HttpMethod.GET, "/api/usuarios/me").status)
        assertEquals(403, chamar(HttpMethod.GET, "/api/outra-rota", "Bearer token-a").status)
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    class TestConfiguration {
        @Bean
        fun tokenService(): FirebaseTokenService = Mockito.mock(FirebaseTokenService::class.java)

        @Bean
        fun publicacaoService(): PublicacaoService = Mockito.mock(PublicacaoService::class.java)

        @Bean
        fun publicacaoController(service: PublicacaoService) = PublicacaoController(service)

        @Bean
        fun publicacaoExceptionHandler() = PublicacaoExceptionHandler()
    }
}
