package br.com.kinesisapi.kinesis.jornada

import br.com.kinesisapi.kinesis.controller.*
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import tools.jackson.databind.JsonNode
import kotlin.test.*

class JornadaControllerTest {
    private val f = JornadaFixture()
    private val mvc = MockMvcBuilders.standaloneSetup(JornadaController(f.service))
        .setControllerAdvice(JornadaExceptionHandler())
        .setMessageConverters(JacksonJsonHttpMessageConverter(f.mapper)).build()
    private val autenticacao = UsernamePasswordAuthenticationToken("uid-a", null, emptyList())

    @Test
    fun fluxoHttpConcluiRepeteConsultaEImpedeOutraTrilha() {
        val criada = mvc.perform(post("/api/jornadas").principal(autenticacao)
            .contentType(MediaType.APPLICATION_JSON).content("""{"tema":"ambos"}"""))
            .andReturn().response
        assertEquals(201, criada.status)
        val id = f.mapper.readTree(criada.contentAsString)["id"].asString()
        var ultimaResposta: JsonNode? = null
        f.catalogo.obter("ambos").etapas.forEach { etapa ->
            val detalhe = mvc.perform(get("/api/jornadas/$id/etapas/${etapa.id}").principal(autenticacao))
                .andReturn().response
            assertEquals(200, detalhe.status)
            assertEquals(2, f.mapper.readTree(detalhe.contentAsString)["tarefas"].size())
            val concluida = mvc.perform(put("/api/jornadas/$id/etapas/${etapa.id}/conclusao")
                .principal(autenticacao).contentType(MediaType.APPLICATION_JSON)
                .content("""{"tarefasMarcadas":["${etapa.tarefas.first().id}"]}"""))
                .andReturn().response
            assertEquals(200, concluida.status)
            ultimaResposta = f.mapper.readTree(concluida.contentAsString)
        }
        val repetida = mvc.perform(put("/api/jornadas/$id/etapas/montar_plano/conclusao")
            .principal(autenticacao).contentType(MediaType.APPLICATION_JSON)
            .content("""{"tarefasMarcadas":["preparar_pedido"]}""")).andReturn().response
        val atual = mvc.perform(get("/api/jornadas/atual").principal(autenticacao)).andReturn().response
        listOf(requireNotNull(ultimaResposta), f.mapper.readTree(repetida.contentAsString),
            f.mapper.readTree(atual.contentAsString)).forEach { resposta ->
            assertEquals(150, resposta["xp"].intValue())
            assertEquals(100, resposta["progresso"].intValue())
            assertEquals("concluida", resposta["status"].asString())
            assertTrue(resposta.has("faseAtual"))
            assertTrue(resposta["faseAtual"].isNull)
            assertFalse(resposta.has("usuarioId"))
            assertFalse(resposta.has("firebaseUid"))
            assertEquals(3, resposta["etapas"].size())
            assertTrue(resposta["etapas"].all { !it.has("tarefas") })
        }
        assertEquals(200, repetida.status)
        assertEquals(200, atual.status)
        val reinicio = mvc.perform(post("/api/jornadas").principal(autenticacao)
            .contentType(MediaType.APPLICATION_JSON).content("""{"tema":"alcool"}"""))
            .andReturn().response
        assertEquals(409, reinicio.status)
        assertEquals("REINICIO_INDISPONIVEL", f.mapper.readTree(reinicio.contentAsString)["codigo"].asString())
    }

    @Test
    fun jsonInvalidoCampoAusenteETipoIncorretoRetornam400() {
        listOf("{", "{}", """{"tema":null}""", """{"tema":"inexistente"}""").forEach { corpo ->
            val resposta = mvc.perform(post("/api/jornadas").principal(autenticacao)
                .contentType(MediaType.APPLICATION_JSON).content(corpo)).andReturn().response
            assertEquals(400, resposta.status)
            assertEquals("DADOS_INVALIDOS", f.mapper.readTree(resposta.contentAsString)["codigo"].asString())
        }
    }

    @Test
    fun perfilAusenteENaoAutenticadoPossuemErrosContratuais() {
        val semPerfil = mvc.perform(get("/api/jornadas/atual").principal(
            UsernamePasswordAuthenticationToken("uid-sem-perfil", null, emptyList())))
            .andReturn().response
        assertEquals(404, semPerfil.status)
        assertEquals("PERFIL_NAO_ENCONTRADO", f.mapper.readTree(semPerfil.contentAsString)["codigo"].asString())
        val semLogin = mvc.perform(get("/api/jornadas/atual")).andReturn().response
        assertEquals(401, semLogin.status)
    }

    @Test
    fun identificadorDeOutroUsuarioNoCorpoNuncaAutorizaAcesso() {
        val criada = mvc.perform(post("/api/jornadas").principal(autenticacao)
            .contentType(MediaType.APPLICATION_JSON).content("""{"tema":"alcool"}"""))
            .andReturn().response
        val id = f.mapper.readTree(criada.contentAsString)["id"].asString()
        val resposta = mvc.perform(put("/api/jornadas/$id/etapas/barreira_atrito/conclusao")
            .principal(UsernamePasswordAuthenticationToken("uid-b", null, emptyList()))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"tarefasMarcadas":["guardar_bebida"],"usuarioId":"${f.usuarioId}"}"""))
            .andReturn().response
        assertEquals(404, resposta.status)
        assertEquals(0, f.service.atual("uid-a").xp)
    }
}
