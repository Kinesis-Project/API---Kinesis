package br.com.kinesisapi.kinesis.security

import br.com.kinesisapi.kinesis.controller.ComentarioController
import br.com.kinesisapi.kinesis.controller.PublicacaoExceptionHandler
import br.com.kinesisapi.kinesis.dto.ComentarioResponse
import br.com.kinesisapi.kinesis.dto.PaginaResponse
import br.com.kinesisapi.kinesis.service.ComentarioService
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

/**
 * Integração com a cadeia de segurança REAL (SecurityConfig + FirebaseAuthenticationFilter)
 * para as rotas de comentários. Só o FirebaseTokenService e o ComentarioService são simulados.
 */
class ComentarioSecurityTest {

    private lateinit var context: AnnotationConfigWebApplicationContext
    private lateinit var mvc: MockMvc
    private lateinit var tokenService: FirebaseTokenService
    private lateinit var service: ComentarioService

    private val publicacaoId = "6aec7fdb6fc8ea786e7c1ba7"
    private val comentarioId = "6aec80846fc8ea786e7c1bad"
    private val idMongoA = "6b00ccf082815026dfc07e63"

    private val rotas = listOf(
        HttpMethod.POST to "/api/publicacoes/$publicacaoId/comentarios",
        HttpMethod.GET to "/api/publicacoes/$publicacaoId/comentarios",
        HttpMethod.PUT to "/api/comentarios/$comentarioId",
        HttpMethod.DELETE to "/api/comentarios/$comentarioId",
    )

    @BeforeEach
    fun preparar() {
        context = AnnotationConfigWebApplicationContext()
        context.servletContext = MockServletContext()
        context.register(TestConfiguration::class.java, SecurityConfig::class.java)
        context.refresh()
        tokenService = context.getBean(FirebaseTokenService::class.java)
        service = context.getBean(ComentarioService::class.java)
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
                if (metodo == HttpMethod.POST || metodo == HttpMethod.PUT) {
                    contentType(MediaType.APPLICATION_JSON).content("""{"texto":"Oi"}""")
                }
            }
        ).andReturn().response

    @Test
    fun `sem token todas as rotas retornam 401 e o service nao e chamado`() {
        rotas.forEach { (metodo, rota) ->
            assertEquals(401, chamar(metodo, rota).status, "$metodo $rota")
            assertEquals(401, chamar(metodo, rota, null, "X-Usuario-Id" to idMongoA).status, "$metodo $rota")
        }
        Mockito.verifyNoInteractions(service, tokenService)
    }

    @Test
    fun `token invalido ou expirado retorna 401`() {
        val expirado = Mockito.mock(FirebaseAuthException::class.java)
        Mockito.`when`(tokenService.verificarEObterUid("token-expirado")).thenAnswer { throw expirado }

        rotas.forEach { (metodo, rota) ->
            assertEquals(401, chamar(metodo, rota, "Bearer token-expirado").status, "$metodo $rota")
            assertEquals(401, chamar(metodo, rota, "Basic ficticio").status, "$metodo $rota")
        }
        Mockito.verifyNoInteractions(service)
    }

    @Test
    fun `token valido libera todas as rotas e entrega o Firebase UID ao service`() {
        val resposta = ComentarioResponse(comentarioId, publicacaoId, "Oi", "Ana", Instant.EPOCH,
            editado = false, minha = true, podeRemover = true)
        Mockito.`when`(service.criar("firebase-uid-A", publicacaoId, "Oi")).thenReturn(resposta)
        Mockito.`when`(service.listar("firebase-uid-A", publicacaoId, 0, 20))
            .thenReturn(PaginaResponse(listOf(resposta), 0, 20, 1, 1))
        Mockito.`when`(service.editar("firebase-uid-A", comentarioId, "Oi")).thenReturn(resposta)

        rotas.forEach { (metodo, rota) ->
            val status = chamar(metodo, rota, "Bearer token-a").status
            assert(status in 200..299) { "$metodo $rota retornou $status" }
        }
        Mockito.verify(service).criar("firebase-uid-A", publicacaoId, "Oi")
        Mockito.verify(service).listar("firebase-uid-A", publicacaoId, 0, 20)
        Mockito.verify(service).editar("firebase-uid-A", comentarioId, "Oi")
        Mockito.verify(service).remover("firebase-uid-A", comentarioId)
    }

    @Test
    fun `usuario B nao consegue agir como A usando X-Usuario-Id`() {
        chamar(HttpMethod.PUT, "/api/comentarios/$comentarioId", "Bearer token-b", "X-Usuario-Id" to idMongoA)
        chamar(HttpMethod.DELETE, "/api/comentarios/$comentarioId", "Bearer token-b", "X-Usuario-Id" to idMongoA)

        Mockito.verify(service).editar("firebase-uid-B", comentarioId, "Oi")
        Mockito.verify(service).remover("firebase-uid-B", comentarioId)
        Mockito.verify(service, Mockito.never()).remover("firebase-uid-A", comentarioId)
    }

    @Test
    fun `rotas fora das liberadas continuam bloqueadas mesmo com token`() {
        assertEquals(403, chamar(HttpMethod.GET, "/api/comentarios-falsa", "Bearer token-a").status)
        assertEquals(403, chamar(HttpMethod.GET, "/api/outra-rota", "Bearer token-a").status)
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    class TestConfiguration {
        @Bean
        fun tokenService(): FirebaseTokenService = Mockito.mock(FirebaseTokenService::class.java)

        @Bean
        fun comentarioService(): ComentarioService = Mockito.mock(ComentarioService::class.java)

        @Bean
        fun comentarioController(service: ComentarioService) = ComentarioController(service)

        @Bean
        fun exceptionHandler() = PublicacaoExceptionHandler()
    }
}
