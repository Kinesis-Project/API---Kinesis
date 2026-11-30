package br.com.kinesisapi.kinesis.checkin

import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.data.domain.Sort
import br.com.kinesisapi.kinesis.model.*
import br.com.kinesisapi.kinesis.dto.checkin.CheckinEntrada
import br.com.kinesisapi.kinesis.service.CheckinErro
import java.time.Instant
import java.util.Date
import kotlin.test.*

class CheckinControllerTest {
    private val f = CheckinFixture()
    private fun erro(corpo: String, codigo: String) {
        val json = f.mapper.readTree(corpo)
        assertEquals(codigo, json["codigo"].asString())
        assertTrue(json["erro"].asString().isNotBlank())
        assertEquals(2, json.size())
    }
    @Test fun extremosInteirosCriamRegistrosComDataUtcSemDadosPessoais() {
        listOf(0, 10).forEach { valor ->
            val r = f.post("""{"intensidade":$valor}""")
            assertEquals(201, r.status)
            val json = f.mapper.readTree(r.contentAsString)
            assertEquals(5, json.size())
            assertEquals(valor, json["intensidade"].intValue())
            assertEquals("", json["observacao"].asString())
            assertTrue(json["jornadaId"].isNull)
            assertTrue(json["id"].asString().matches(Regex("[0-9a-f]{24}")))
            assertTrue(json["dataRegistro"].asString().endsWith("Z"))
            assertTrue(Instant.parse(json["dataRegistro"].asString()).isAfter(Instant.now().minusSeconds(60)))
        }
        assertEquals(2, f.repo.dados.size)
    }
    @Test fun rejeitaTodasAsCoercoesDeIntensidadeNoJson() {
        listOf("{}", "null", "[]", "{", "", "true", "7", """{"intensidade":0} {}""", """{"intensidade":0} lixo""").plus(
            listOf("null", "\"7\"", "7.0", "7.5", "true", "false", "-1", "11", "999999999999999999999")
                .map { """{"intensidade":$it}""" }).forEach { corpo ->
            val r = f.post(corpo)
            assertEquals(400, r.status, corpo)
            erro(r.contentAsString, "DADOS_INVALIDOS")
        }
        assertTrue(f.repo.dados.isEmpty())
    }
    @Test fun observacaoAusenteNulaOuEspacosViraStringVazia() {
        listOf("", ",\"observacao\":null", ",\"observacao\":\"   \\t \\n \"").forEach { extra ->
            val r = f.post("""{"intensidade":7$extra}""")
            assertEquals(201, r.status)
            assertEquals("", f.mapper.readTree(r.contentAsString)["observacao"].asString())
        }
    }
    @Test fun limiteContaPontosDeCodigoInclusiveEmojiDepoisDoTrim() {
        listOf("a".repeat(500), "🙂".repeat(500), "a".repeat(499) + "🙂").forEach { texto ->
            val r = f.post(f.mapper.writeValueAsString(mapOf("intensidade" to 7, "observacao" to "  $texto  ")))
            assertEquals(201, r.status)
            assertEquals(texto, f.mapper.readTree(r.contentAsString)["observacao"].asString())
        }
        listOf("a".repeat(501), "🙂".repeat(501), "a".repeat(500) + "🙂").forEach { texto ->
            val r = f.post(f.mapper.writeValueAsString(mapOf("intensidade" to 7, "observacao" to texto)))
            assertEquals(400, r.status)
            erro(r.contentAsString, "DADOS_INVALIDOS")
        }
    }
    @Test fun rejeitaTiposDeObservacaoEQualquerCampoExtraMesmoNulo() {
        listOf("7", "true", "[]", "{}").map { """{"intensidade":7,"observacao":$it}""" }
            .plus(listOf("id", "usuarioId", "jornadaId", "dataRegistro", "outro").map {
                """{"intensidade":7,"$it":null}""" }).forEach { corpo ->
                val r = f.post(corpo)
                assertEquals(400, r.status)
                erro(r.contentAsString, "DADOS_INVALIDOS")
            }
    }
    @Test fun vinculoHistoricoNaoMudaNemConcedeXpOuProgresso() {
        val ativa = f.jornada()
        Mockito.`when`(f.jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(f.a)).thenReturn(ativa)
        val criada = f.mapper.readTree(f.post("""{"intensidade":7}""").contentAsString)
        assertEquals(ativa.id, criada["jornadaId"].asString())
        Mockito.`when`(f.jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(f.a))
            .thenReturn(ativa.copy(status = "concluida"))
        assertTrue(f.mapper.readTree(f.post("""{"intensidade":3}""").contentAsString)["jornadaId"].isNull)
        assertEquals(ativa.id, f.mapper.readTree(f.get("/${criada["id"].asString()}").contentAsString)["jornadaId"].asString())
        assertEquals(50, ativa.xp)
        assertEquals(25, ativa.progresso)
        Mockito.verify(f.jornadas, Mockito.times(2)).findFirstByUsuarioIdOrderByDataInicioDescIdDesc(f.a)
        Mockito.verifyNoMoreInteractions(f.jornadas)
    }
    @Test fun conclusaoLegadaDeTodasAsEtapasEncerraVinculo() {
        val legada = f.jornada(etapas = listOf(Etapa("Antiga", "Histórico", true)))
        Mockito.`when`(f.jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(f.a)).thenReturn(legada)
        val r = f.post("""{"intensidade":0}""")
        assertEquals(201, r.status)
        assertTrue(f.mapper.readTree(r.contentAsString)["jornadaId"].isNull)
        assertEquals(legada, f.jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(f.a))
    }
    @Test fun historicoPaginadoOrdenaPorDataEIdDecrescentesEIsolaContas() {
        val ids = (1..5).map { it.toString(16).padStart(24, '0') }
        ids.forEachIndexed { i, id -> f.repo.dados[id] = Chekins(id, f.a, i, "", Date(if (i == 0) 0 else 1000)) }
        f.post("""{"intensidade":10}""", "uid-b")
        val primeira = f.mapper.readTree(f.get("?page=0&size=2").contentAsString)
        assertEquals(listOf(ids[4], ids[3]), primeira["itens"].toList().map { it["id"].asString() })
        assertTrue(primeira["temProxima"].booleanValue())
        val (dono, pageable) = requireNotNull(f.repo.consulta)
        assertEquals(f.a, dono)
        assertEquals(Sort.by(Sort.Direction.DESC, "dataRegistro", "id"), pageable.sort)
        val ultima = f.mapper.readTree(f.get("?page=2&size=2").contentAsString)
        assertEquals(listOf(ids[0]), ultima["itens"].toList().map { it["id"].asString() })
        assertFalse(ultima["temProxima"].booleanValue())
        assertEquals(1, f.mapper.readTree(f.get(uid = "uid-b").contentAsString)["itens"].size())
        listOf(3, Int.MAX_VALUE).forEach { page ->
            val alem = f.mapper.readTree(f.get("?page=$page&size=100").contentAsString)
            assertEquals(0, alem["itens"].size())
            assertEquals(page, alem["page"].intValue())
            assertEquals(100, alem["size"].intValue())
            assertFalse(alem["temProxima"].booleanValue())
        }
    }
    @Test fun doisPostsNoMesmoDiaSaoRegistrosDiferentesComPadroesDePaginacao() {
        repeat(2) { assertEquals(201, f.post("""{"intensidade":0}""").status) }
        val json = f.mapper.readTree(f.get().contentAsString)
        assertEquals(2, json["itens"].size())
        assertEquals(0, json["page"].intValue())
        assertEquals(20, json["size"].intValue())
        assertFalse(json["temProxima"].booleanValue())
        assertNotEquals(json["itens"][0]["id"], json["itens"][1]["id"])
    }
    @Test fun paginaVaziaPreservaParametrosERejeitaPaginacaoInvalida() {
        val r = f.get("?page=3&size=10")
        assertEquals(200, r.status)
        assertEquals(f.mapper.readTree("""{"itens":[],"page":3,"size":10,"temProxima":false}"""), f.mapper.readTree(r.contentAsString))
        listOf("page=-1", "size=0", "size=101", "page=1.0", "size=1.5", "page=abc", "size=true",
            "page=2147483648", "page=", "size=").forEach { query ->
            val invalida = f.get("?$query")
            assertEquals(400, invalida.status, query)
            erro(invalida.contentAsString, "DADOS_INVALIDOS")
        }
        assertEquals(200, f.get("?size=1").status)
        assertEquals(200, f.get("?size=100").status)
    }
    @Test fun consultaDeOutraContaEInexistentePossuemExatamenteMesmoCorpo() {
        val id = f.mapper.readTree(f.post("""{"intensidade":0}""").contentAsString)["id"].asString()
        val alheio = f.get("/$id", "uid-b")
        val ausente = f.get("/ffffffffffffffffffffffff", "uid-b")
        assertEquals(404, alheio.status)
        assertEquals(404, ausente.status)
        assertEquals(ausente.contentAsString, alheio.contentAsString)
        erro(alheio.contentAsString, "CHECKIN_NAO_ENCONTRADO")
        assertEquals(200, f.get("/${id.uppercase()}").status)
    }
    @Test fun idsMalformadosSaoRejeitados() {
        listOf("abc", "g".repeat(24), "a".repeat(23), "a".repeat(25)).forEach {
            val r = f.get("/$it")
            assertEquals(400, r.status)
            erro(r.contentAsString, "DADOS_INVALIDOS")
        }
    }
    @Test fun todasOperacoesExigemPerfilUtilizavel() {
        listOf("sem-perfil", "perfil-invalido", "perfil-sem-id").forEach { uid ->
            if (uid != "sem-perfil") Mockito.`when`(f.usuarios.findByFirebaseUid(uid))
                .thenReturn(f.usuario(f.a).copy(id = if (uid == "perfil-sem-id") null else "incorreto"))
            listOf(f.post("""{"intensidade":0}""", uid), f.get(uid = uid), f.get("/ffffffffffffffffffffffff", uid)).forEach { r ->
                assertEquals(404, r.status)
                erro(r.contentAsString, "PERFIL_NAO_ENCONTRADO")
            }
        }
        assertTrue(f.repo.dados.isEmpty())
    }
    @Test fun serviceRejeitaIdentidadeAusente() {
        val erro = assertFailsWith<CheckinErro> { f.service.criar(null, CheckinEntrada(0, "")) }
        assertEquals(401, erro.status)
        assertEquals("NAO_AUTENTICADO", erro.codigo)
    }
    @Test fun iniciarOutraTrilhaPreservaVinculoSalvoAnteriormente() {
        val primeira = f.jornada()
        Mockito.`when`(f.jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(f.a)).thenReturn(primeira)
        val antiga = f.mapper.readTree(f.post("""{"intensidade":0}""").contentAsString)
        val segunda = primeira.copy(id = "000000000000000000000011", dataInicio = Date())
        Mockito.`when`(f.jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(f.a)).thenReturn(segunda)
        val nova = f.mapper.readTree(f.post("""{"intensidade":0}""").contentAsString)
        assertEquals(segunda.id, nova["jornadaId"].asString())
        assertEquals(primeira.id, f.mapper.readTree(f.get("/${antiga["id"].asString()}").contentAsString)["jornadaId"].asString())
    }
}
