package br.com.kinesisapi.kinesis.security

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.mock.web.MockServletContext
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.core.Authentication
import org.springframework.security.web.FilterChainProxy
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.*
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JornadaSecurityTest {
    private lateinit var context: AnnotationConfigWebApplicationContext
    private lateinit var mvc: MockMvc
    private lateinit var tokenService: FirebaseTokenService

    private val rotas = listOf(
        HttpMethod.POST to "/api/jornadas",
        HttpMethod.GET to "/api/jornadas/atual",
        HttpMethod.GET to "/api/jornadas/jornada-ficticia/etapas/etapa-ficticia",
        HttpMethod.PUT to "/api/jornadas/jornada-ficticia/etapas/etapa-ficticia/conclusao"
    )

    @BeforeEach
    fun preparar() {
        context = AnnotationConfigWebApplicationContext()
        context.servletContext = MockServletContext()
        context.register(TestConfiguration::class.java, SecurityConfig::class.java)
        context.refresh()
        tokenService = context.getBean(FirebaseTokenService::class.java)
        mvc = MockMvcBuilders.webAppContextSetup(context)
            .addFilters<org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder>(
                context.getBean(FilterChainProxy::class.java)
            ).build()
    }

    @AfterEach
    fun encerrar() {
        context.close()
    }

    @Test
    fun todasAsRotasExigemToken() {
        rotas.forEach { (metodo, rota) ->
            val resposta = mvc.perform(request(metodo, rota)).andReturn().response
            assertEquals(401, resposta.status)
            assertEquals("application/json;charset=UTF-8", resposta.contentType)
            assertEquals(
                """{"erro":"Autenticação necessária.","codigo":"NAO_AUTENTICADO"}""",
                resposta.contentAsString
            )
        }
        Mockito.verifyNoInteractions(tokenService)
    }

    @Test
    fun rejeitaCabecalhoInvalidoOuTokenVazio() {
        listOf("Basic ficticio", "Bearer ").forEach { cabecalho ->
            val resposta = mvc.perform(request(HttpMethod.GET, "/api/jornadas/atual")
                .header("Authorization", cabecalho)).andReturn().response
            assertEquals(401, resposta.status)
            assertTrue(resposta.contentAsString.contains("NAO_AUTENTICADO"))
        }
        Mockito.verifyNoInteractions(tokenService)
    }

    @Test
    fun tokenRejeitadoNaoExpoeDetalhesInternos() {
        Mockito.`when`(tokenService.verificarEObterUid("token-ficticio"))
            .thenThrow(IllegalArgumentException("detalhe-interno-ficticio"))
        val resposta = mvc.perform(request(HttpMethod.GET, "/api/jornadas/atual")
            .header("Authorization", "Bearer token-ficticio")).andReturn().response
        assertEquals(401, resposta.status)
        assertTrue(resposta.contentAsString.contains("NAO_AUTENTICADO"))
        assertFalse(resposta.contentAsString.contains("detalhe-interno-ficticio"))
    }

    @Test
    fun tokenValidadoDisponibilizaUidEmTodasAsRotas() {
        Mockito.`when`(tokenService.verificarEObterUid("token-ficticio"))
            .thenReturn("uid-ficticio")
        rotas.forEach { (metodo, rota) ->
            val resposta = mvc.perform(request(metodo, rota)
                .header("Authorization", "Bearer token-ficticio")).andReturn().response
            assertEquals(200, resposta.status)
            assertEquals("uid-ficticio", resposta.contentAsString)
        }
    }

    @Test
    fun preservaRotaPublicaDeStatus() {
        val resposta = mvc.perform(request(HttpMethod.GET, "/api/status")).andReturn().response
        assertEquals(200, resposta.status)
        Mockito.verifyNoInteractions(tokenService)
    }

    @Test
    fun preservaRespostaDeAutenticacaoDosUsuarios() {
        val resposta = mvc.perform(request(HttpMethod.GET, "/api/usuarios/me")
            .header("Authorization", "Basic ficticio")).andReturn().response
        assertEquals(401, resposta.status)
        assertEquals("", resposta.contentAsString)
    }

    @Test
    fun outrasRotasContinuamBloqueadasMesmoComTokenValido() {
        Mockito.`when`(tokenService.verificarEObterUid("token-ficticio"))
            .thenReturn("uid-ficticio")
        val resposta = mvc.perform(request(HttpMethod.GET, "/api/outra-rota")
            .header("Authorization", "Bearer token-ficticio")).andReturn().response
        assertEquals(403, resposta.status)
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    class TestConfiguration {
        @Bean
        fun tokenService(): FirebaseTokenService = Mockito.mock(FirebaseTokenService::class.java)

        @Bean
        fun endpoints() = EndpointsFicticios()
    }

    @RestController
    class EndpointsFicticios {
        @RequestMapping(
            "/api/jornadas", "/api/jornadas/atual",
            "/api/jornadas/{jornadaId}/etapas/{etapaId}",
            "/api/jornadas/{jornadaId}/etapas/{etapaId}/conclusao"
        )
        fun jornada(authentication: Authentication): String = authentication.name

        @GetMapping("/api/status")
        fun status(): String = "OK"
    }
}
