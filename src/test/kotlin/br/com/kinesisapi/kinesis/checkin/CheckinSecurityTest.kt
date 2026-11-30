package br.com.kinesisapi.kinesis.checkin

import br.com.kinesisapi.kinesis.controller.*
import br.com.kinesisapi.kinesis.security.*
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.AuthErrorCode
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import kotlin.test.*

class CheckinSecurityTest {
    private lateinit var context: AnnotationConfigWebApplicationContext
    private lateinit var mvc: MockMvc
    private lateinit var token: FirebaseTokenService
    private val rotas = listOf(HttpMethod.POST to "/api/checkins", HttpMethod.GET to "/api/checkins",
        HttpMethod.GET to "/api/checkins/ffffffffffffffffffffffff")
    @BeforeEach fun preparar() {
        context = AnnotationConfigWebApplicationContext()
        context.servletContext = MockServletContext()
        context.register(Config::class.java, SecurityConfig::class.java)
        context.refresh()
        token = context.getBean(FirebaseTokenService::class.java)
        mvc = MockMvcBuilders.webAppContextSetup(context)
            .addFilters<org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder>(context.getBean(FilterChainProxy::class.java)).build()
    }
    @AfterEach fun encerrar() = context.close()
    @Test fun tresRotasRecusamTokenAusenteInvalidoEVencidoAntesDoController() {
        listOf("invalido" to AuthErrorCode.INVALID_ID_TOKEN, "vencido" to AuthErrorCode.EXPIRED_ID_TOKEN).forEach { (valor, codigo) ->
            val falha = Mockito.mock(FirebaseAuthException::class.java)
            Mockito.`when`(falha.authErrorCode).thenReturn(codigo)
            Mockito.`when`(token.verificarEObterUid(valor)).thenAnswer { throw falha }
        }
        rotas.forEach { (metodo, caminho) ->
            listOf(null, "Bearer invalido", "Bearer vencido", "Basic ficticio", "Bearer ").forEach { header ->
                val req = request(metodo, caminho).contentType(MediaType.APPLICATION_JSON).content("""{"intensidade":0}""")
                if (header != null) req.header("Authorization", header)
                val r = mvc.perform(req).andReturn().response
                assertEquals(401, r.status, "$metodo $caminho $header")
                assertEquals("application/json;charset=UTF-8", r.contentType)
                val json = context.getBean(CheckinFixture::class.java).mapper.readTree(r.contentAsString)
                assertEquals("NAO_AUTENTICADO", json["codigo"].asString())
                assertEquals("Autenticação necessária.", json["erro"].asString())
                assertEquals(2, json.size())
                assertFalse(r.contentAsString.contains("segredo-ficticio"))
            }
        }
        val f = context.getBean(CheckinFixture::class.java)
        Mockito.verify(f.usuarios, Mockito.never()).findByFirebaseUid(Mockito.anyString())
        assertTrue(f.repo.dados.isEmpty())
    }
    @Test fun tokenValidoPercorreFiltroControllerServiceEIsolaDuasContas() {
        Mockito.`when`(token.verificarEObterUid("token-a")).thenReturn("uid-a")
        Mockito.`when`(token.verificarEObterUid("token-b")).thenReturn("uid-b")
        val f = context.getBean(CheckinFixture::class.java)
        val r = mvc.perform(post("/api/checkins").header("Authorization", "Bearer token-a")
            .contentType(MediaType.APPLICATION_JSON).content("""{"intensidade":0}""")).andReturn().response
        assertEquals(201, r.status)
        val id = f.mapper.readTree(r.contentAsString)["id"].asString()
        assertEquals(200, mvc.perform(get("/api/checkins/$id").header("Authorization", "Bearer token-a")).andReturn().response.status)
        val listaB = mvc.perform(get("/api/checkins").header("Authorization", "Bearer token-b")).andReturn().response
        assertEquals(200, listaB.status)
        assertEquals(0, f.mapper.readTree(listaB.contentAsString)["itens"].size())
        val outro = mvc.perform(get("/api/checkins/$id").header("Authorization", "Bearer token-b")).andReturn().response
        val ausente = mvc.perform(get("/api/checkins/ffffffffffffffffffffffff").header("Authorization", "Bearer token-b")).andReturn().response
        assertEquals(404, outro.status)
        assertEquals(ausente.contentAsString, outro.contentAsString)
        assertEquals(403, mvc.perform(get("/api/nao-autorizada").header("Authorization", "Bearer token-a")).andReturn().response.status)
    }
    @Test fun tokenValidoSemPerfilRetorna404NasTresRotas() {
        Mockito.`when`(token.verificarEObterUid("sem-perfil")).thenReturn("uid-sem-perfil")
        rotas.forEach { (metodo, caminho) ->
            val r = mvc.perform(request(metodo, caminho).header("Authorization", "Bearer sem-perfil")
                .contentType(MediaType.APPLICATION_JSON).content("""{"intensidade":0}""")).andReturn().response
            assertEquals(404, r.status)
            assertTrue(r.contentAsString.contains("PERFIL_NAO_ENCONTRADO"))
        }
    }
    @Configuration @EnableWebMvc @EnableWebSecurity
    class Config {
        @Bean fun tokenService(): FirebaseTokenService = Mockito.mock(FirebaseTokenService::class.java)
        @Bean fun fixture() = CheckinFixture()
        @Bean fun controller(f: CheckinFixture) = CheckinController(f.service)
        @Bean fun handler() = CheckinExceptionHandler()
    }
}
