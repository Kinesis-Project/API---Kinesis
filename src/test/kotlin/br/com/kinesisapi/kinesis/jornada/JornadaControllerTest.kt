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
    fun fluxoHttpAcumulaMarcacoesConcluiCom200XpEPermiteOutraTrilha() {
        val criada = mvc.perform(post("/api/jornadas").principal(autenticacao)
            .contentType(MediaType.APPLICATION_JSON).content("""{"tema":"ambos"}"""))
            .andReturn().response
        assertEquals(201, criada.status)
        val id = f.mapper.readTree(criada.contentAsString)["id"].asString()
        var ultimaResposta: JsonNode? = null
        f.catalogo.obter("ambos").etapas.forEachIndexed { indice, etapa ->
            val detalhe = mvc.perform(get("/api/jornadas/$id/etapas/${etapa.id}").principal(autenticacao))
                .andReturn().response
            assertEquals(200, detalhe.status)
            val jsonDetalhe = f.mapper.readTree(detalhe.contentAsString)
            assertEquals(3, jsonDetalhe["tarefas"].size())
            assertEquals(604800, jsonDetalhe["duracaoSegundos"].intValue())
            val parcial = mvc.perform(put("/api/jornadas/$id/etapas/${etapa.id}/conclusao")
                .principal(autenticacao).contentType(MediaType.APPLICATION_JSON)
                .content("""{"tarefasMarcadas":["${etapa.tarefas.first().id}"]}"""))
                .andReturn().response
            assertEquals(409, parcial.status)
            assertEquals("TAREFAS_PENDENTES", f.mapper.readTree(parcial.contentAsString)["codigo"].asString())
            val restantes = etapa.tarefas.drop(1).map { it.id }
            val concluida = mvc.perform(put("/api/jornadas/$id/etapas/${etapa.id}/conclusao")
                .principal(autenticacao).contentType(MediaType.APPLICATION_JSON)
                .content(f.mapper.writeValueAsString(mapOf("tarefasMarcadas" to restantes))))
                .andReturn().response
            assertEquals(200, concluida.status)
            ultimaResposta = f.mapper.readTree(concluida.contentAsString)
            assertEquals((indice + 1) * 25, ultimaResposta["progresso"].intValue())
        }
        val repetida = mvc.perform(put("/api/jornadas/$id/etapas/ambos-e04/conclusao")
            .principal(autenticacao).contentType(MediaType.APPLICATION_JSON)
            .content("""{"tarefasMarcadas":[]}""")).andReturn().response
        val atual = mvc.perform(get("/api/jornadas/atual").principal(autenticacao)).andReturn().response
        listOf(requireNotNull(ultimaResposta), f.mapper.readTree(repetida.contentAsString),
            f.mapper.readTree(atual.contentAsString)).forEach { resposta ->
            assertEquals(200, resposta["xp"].intValue())
            assertEquals(100, resposta["progresso"].intValue())
            assertEquals("concluida", resposta["status"].asString())
            assertEquals(4, resposta["faseAtual"].intValue())
            assertFalse(resposta.has("usuarioId"))
            assertFalse(resposta.has("firebaseUid"))
            assertEquals(4, resposta["etapas"].size())
            assertTrue(resposta["etapas"].all { !it.has("tarefas") })
        }
        assertEquals(200, repetida.status)
        assertEquals(200, atual.status)
        val nova = mvc.perform(post("/api/jornadas").principal(autenticacao)
            .contentType(MediaType.APPLICATION_JSON).content("""{"tema":"alcool"}"""))
            .andReturn().response
        assertEquals(201, nova.status)
        assertNotEquals(id, f.mapper.readTree(nova.contentAsString)["id"].asString())
        assertEquals(0, f.mapper.readTree(nova.contentAsString)["xp"].intValue())
        assertEquals(2, f.jornadas.dados.size)
        assertEquals(200, f.jornadas.dados[id]?.xp)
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
        val resposta = mvc.perform(put("/api/jornadas/$id/etapas/alcool-e01/conclusao")
            .principal(UsernamePasswordAuthenticationToken("uid-b", null, emptyList()))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"tarefasMarcadas":["alcool-e01-t01"],"usuarioId":"${f.usuarioId}"}"""))
            .andReturn().response
        assertEquals(404, resposta.status)
        assertEquals(0, f.service.atual("uid-a").xp)
    }
}
