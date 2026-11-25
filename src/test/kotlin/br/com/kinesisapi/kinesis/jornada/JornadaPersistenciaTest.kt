package br.com.kinesisapi.kinesis.jornada

import br.com.kinesisapi.kinesis.model.*
import br.com.kinesisapi.kinesis.repository.JornadaOperacoesImpl
import com.mongodb.client.result.UpdateResult
import org.bson.Document
import org.bson.types.ObjectId
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.dao.DuplicateKeyException
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.index.Index
import org.springframework.data.mongodb.core.index.IndexDefinition
import org.springframework.data.mongodb.core.index.IndexOperations
import org.springframework.data.mongodb.core.convert.*
import org.springframework.data.mongodb.core.mapping.MongoMappingContext
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import java.util.Date
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*

class JornadaPersistenciaTest {
    private fun converter(): MappingMongoConverter {
        val conversions = MongoCustomConversions.create { }
        val context = MongoMappingContext()
        context.setSimpleTypeHolder(conversions.simpleTypeHolder)
        context.setInitialEntitySet(setOf(Jornada::class.java))
        context.afterPropertiesSet()
        return MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context).also {
            it.setCustomConversions(conversions)
            it.afterPropertiesSet()
        }
    }

    private fun antiga(): Document = Document("_id", "jornada-antiga")
        .append("_class", "br.com.kinesisapi.kinesis.model.jornadas")
        .append("tipoJornada", "tipo-historico").append("tema", "alcool")
        .append("nome", "Nome histórico").append("descricao", "Descrição histórica")
        .append("progresso", 0).append("status", "em_andamento")
        .append("dataInicio", Date(0)).append("usuarioId", ObjectId("000000000000000000000001"))
        .append("campoHistorico", "preservar")
        .append("etapas", listOf(Document("nome", "Barreira de Atrito")
            .append("descricao", "Descrição da etapa antiga").append("status", false)
            .append("campoAntigoDaEtapa", "preservar também")))

    @Test
    fun documentoSemNovosCamposEClasseAntigaContinuaLegivel() {
        val converter = converter()
        val documento = antiga()
        val original = documento.toJson()
        val jornada = converter.read(Jornada::class.java, documento)
        assertEquals(1, jornada.versaoTrilha)
        assertEquals(0, jornada.xp)
        assertEquals("", jornada.etapas.first().id)
        assertEquals(0, jornada.etapas.first().ordem)
        assertEquals(50, jornada.etapas.first().xpRecompensa)
        assertEquals("jornada-antiga", jornada.id)
        assertEquals("Nome histórico", jornada.nome)
        assertEquals(original, documento.toJson())
        val escrito = Document()
        converter.write(jornada, escrito)
        assertEquals("br.com.kinesisapi.kinesis.model.jornadas", escrito["_class"])
        listOf("_id", "tipoJornada", "tema", "nome", "descricao", "progresso", "status", "usuarioId", "dataInicio")
            .forEach { assertEquals(documento[it], escrito[it]) }
    }

    @Test
    fun leituraConcluidaLegadaPreservaHistoricoSemModificarDocumento() {
        val mapper = converter()
        val casos = listOf(
            Document("concluida", true) to true,
            Document("concluida", false) to false,
            Document("status", true) to true,
            Document("status", false) to false,
            Document("status", false).append("concluida", true) to false,
            Document("status", true).append("concluida", false) to true,
            Document() to false
        )
        casos.forEach { (campos, esperado) ->
            val documento = antiga()
            val etapa = (documento["etapas"] as List<*>).single() as Document
            etapa.remove("status")
            etapa.putAll(campos)
            val original = documento.toJson()
            val jornada = mapper.read(Jornada::class.java, documento)
            assertEquals(esperado, jornada.etapas.single().status, "Formato: ${campos.keys}")
            assertEquals(original, documento.toJson())
            assertEquals("Nome histórico", jornada.nome)
            assertEquals("Descrição da etapa antiga", jornada.etapas.single().descricao)
            val escrito = Document()
            mapper.write(jornada, escrito)
            val etapaEscrita = (escrito["etapas"] as List<*>).single() as Document
            assertEquals(esperado, etapaEscrita["status"])
            assertFalse(etapaEscrita.containsKey("concluida"))
        }
    }

    @Test
    fun etapaLegadaConcluidaNaoPerdeConclusaoNemGanhaXpAoRepetirPut() {
        val documento = antiga()
        val etapa = (documento["etapas"] as List<*>).single() as Document
        etapa.remove("status")
        etapa["concluida"] = true
        val original = documento.toJson()
        val jornada = converter().read(Jornada::class.java, documento)
        val f = JornadaFixture()
        f.jornadas.dados[requireNotNull(jornada.id)] = jornada
        val consulta = f.service.atual("uid-a")
        assertTrue(consulta.etapas.single().concluida)
        assertEquals(100, consulta.progresso)
        assertEquals("concluida", consulta.status)
        assertEquals(4, consulta.faseAtual)
        assertEquals(0, consulta.xp)
        val repetida = f.service.concluir("uid-a", consulta.id, consulta.etapas.single().id,
            br.com.kinesisapi.kinesis.dto.ConcluirEtapaDTO(emptyList()))
        assertEquals(consulta, repetida)
        assertEquals(jornada, f.jornadas.dados[jornada.id])
        assertEquals(original, documento.toJson())
    }
    @Test
    fun insercaoConcorrenteGaranteUmaAtivaEPermiteOutraAposConclusao() {
        val f = JornadaFixture()
        val mongo = Mockito.mock(MongoTemplate::class.java)
        val indices = Mockito.mock(IndexOperations::class.java)
        Mockito.`when`(mongo.indexOps("jornadas")).thenReturn(indices)
        Mockito.`when`(indices.createIndex(Mockito.any(IndexDefinition::class.java) ?: Index()))
            .thenReturn("jornada_ativa_por_usuario")
        val documentos = ConcurrentHashMap<String, Jornada>()
        val trava = Any()
        val jornada = Jornada(tipoJornada = "trilha_transformacao", tema = "alcool", nome = "Fictícia",
            descricao = "Fictícia", progresso = 0, status = "em_andamento", dataInicio = Date(0),
            usuarioId = f.usuarioId, etapas = f.catalogo.obter("alcool").etapas)
        Mockito.`when`(mongo.insert(Mockito.any(Jornada::class.java) ?: jornada)).thenAnswer { invocacao ->
            val valor = invocacao.getArgument<Jornada>(0)
            synchronized(trava) {
                if (documentos.values.any { it.usuarioId == valor.usuarioId && it.status == "em_andamento" })
                    throw DuplicateKeyException("jornada ativa fictícia")
                documentos[requireNotNull(valor.id)] = valor
                valor
            }
        }
        Mockito.`when`(mongo.exists(Mockito.any(Query::class.java) ?: Query(),
            Mockito.eq("jornadas") ?: "jornadas")).thenAnswer { invocacao ->
            val filtro = invocacao.getArgument<Query>(0).queryObject
            documentos.values.any { it.usuarioId == filtro["usuarioId"] && it.status == filtro["status"] }
        }
        val repository = JornadaOperacoesImpl(mongo)
        val executor = Executors.newFixedThreadPool(8)
        try {
            val resultados = executor.invokeAll((1..24).map { Callable { repository.inserirSeAusente(jornada) } })
                .map { it.get() }
            assertEquals(1, resultados.count { it })
            val antigaId = documentos.keys.single()
            val concluida = documentos.getValue(antigaId).copy(status = "concluida", progresso = 100, xp = 200,
                etapas = jornada.etapas.map { it.copy(status = true, tarefas = it.tarefas.map { t -> t.copy(marcada = true) }) })
            documentos[antigaId] = concluida
            assertTrue(repository.inserirSeAusente(jornada))
            assertEquals(2, documentos.size)
            assertEquals(concluida, documentos[antigaId])
            assertEquals(1, documentos.values.count { it.status == "em_andamento" })
            assertTrue(repository.inserirSeAusente(jornada.copy(usuarioId = f.outroId)))
            assertEquals(3, documentos.size)
            val indice = Mockito.mockingDetails(indices).invocations.first { it.method.name == "createIndex" }
                .getArgument<IndexDefinition>(0)
            assertEquals(1, indice.indexKeys["usuarioId"])
            assertEquals(true, indice.indexOptions["unique"])
            assertEquals("em_andamento", (indice.indexOptions["partialFilterExpression"] as Document)["status"])
        } finally { executor.shutdownNow() }
    }
    @Test
    fun atualizacaoAntigaComparaBsonOriginalEPreservaCamposExtras() {
        val mongo = Mockito.mock(MongoTemplate::class.java)
        val converter = converter()
        Mockito.`when`(mongo.converter).thenReturn(converter)
        val original = antiga()
        Mockito.`when`(mongo.findOne(Mockito.any(Query::class.java) ?: Query(),
            Mockito.eq(Document::class.java) ?: Document::class.java,
            Mockito.eq("jornadas") ?: "jornadas")).thenReturn(original)
        var filtro: Document? = null
        var operacao: Document? = null
        Mockito.`when`(mongo.updateFirst(Mockito.any(Query::class.java) ?: Query(),
            Mockito.any(Update::class.java) ?: Update(), Mockito.eq("jornadas") ?: "jornadas"))
            .thenAnswer { invocacao ->
                filtro = invocacao.getArgument<Query>(0).queryObject
                operacao = invocacao.getArgument<Update>(1).updateObject
                UpdateResult.acknowledged(1, 1, null)
            }
        val resultado = JornadaOperacoesImpl(mongo).atualizarComControle("jornada-antiga",
            original["usuarioId"] as ObjectId) { jornada ->
            jornada.copy(etapas = jornada.etapas.map { it.copy(status = true) },
                status = "concluida", progresso = 100, xp = 50)
        }
        assertEquals(50, resultado?.xp)
        assertEquals("jornada-antiga", filtro?.get("_id"))
        assertEquals(original["usuarioId"], filtro?.get("usuarioId"))
        assertTrue(requireNotNull(filtro).containsKey("xp"))
        assertNull(filtro?.get("xp")) // O campo era ausente: não comparar ao default 0.
        assertEquals(original["etapas"], filtro?.get("etapas"))
        val campos = requireNotNull(operacao)["\$set"] as Document
        assertFalse(requireNotNull(operacao).containsKey("\$unset"))
        assertFalse(campos.containsKey("nome"))
        assertFalse(campos.containsKey("campoHistorico"))
        val etapa = (campos["etapas"] as List<*>).single() as Document
        assertEquals("preservar também", etapa["campoAntigoDaEtapa"])
        assertEquals("Descrição da etapa antiga", etapa["descricao"])
        assertEquals(true, etapa["status"])
        assertEquals("preservar", original["campoHistorico"])
    }

    @Test
    fun conflitoConcorrenteReleEstadoAntesDeConcederXpNovamente() {
        val f = JornadaFixture()
        val mapper = converter()
        val mongo = Mockito.mock(MongoTemplate::class.java)
        Mockito.`when`(mongo.converter).thenReturn(mapper)
        val inicio = Jornada(ObjectId().toHexString(), "trilha_transformacao", "alcool", "Fictícia",
            "Fictícia", 0, "em_andamento", Date(0), f.usuarioId, f.catalogo.obter("alcool").etapas)
        val documento = Document().also { mapper.write(inicio, it) }
        val atual = AtomicReference(documento)
        val leituras = AtomicInteger()
        val escritas = AtomicInteger()
        Mockito.`when`(mongo.findOne(Mockito.any(Query::class.java) ?: Query(),
            Mockito.eq(Document::class.java) ?: Document::class.java,
            Mockito.eq("jornadas") ?: "jornadas")).thenAnswer {
            leituras.incrementAndGet()
            atual.get()
        }
        Mockito.`when`(mongo.updateFirst(Mockito.any(Query::class.java) ?: Query(),
            Mockito.any(Update::class.java) ?: Update(), Mockito.eq("jornadas") ?: "jornadas"))
            .thenAnswer {
                escritas.incrementAndGet()
                atual.set(Document().also { doc -> mapper.write(inicio.copy(xp = 50, progresso = 25,
                    etapas = inicio.etapas.mapIndexed { indice, etapa ->
                        if (indice == 0) etapa.copy(status = true) else etapa
                    }), doc) })
                UpdateResult.acknowledged(0, 0, null)
            }
        val resposta = JornadaOperacoesImpl(mongo).atualizarComControle(requireNotNull(inicio.id), f.usuarioId) { j ->
            if (j.etapas.first().status) j else j.copy(xp = j.xp + 50,
                etapas = j.etapas.mapIndexed { indice, etapa -> if (indice == 0) etapa.copy(status = true) else etapa })
        }
        assertEquals(50, resposta?.xp)
        assertEquals(2, leituras.get())
        assertEquals(1, escritas.get())
    }
}
