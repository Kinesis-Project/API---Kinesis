package br.com.kinesisapi.kinesis.jornada

import br.com.kinesisapi.kinesis.dto.*
import br.com.kinesisapi.kinesis.exception.JornadaException
import br.com.kinesisapi.kinesis.model.*
import org.bson.types.ObjectId
import org.junit.jupiter.api.Test
import java.util.Date
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.*

class JornadaServiceTest {
    @Test
    fun catalogoContemExatamenteAsTresTrilhasAprovadas() {
        val f = JornadaFixture()
        val ids = mapOf("alcool" to listOf("barreira_atrito", "simulador_social", "onda_fissura"),
            "pornografia" to listOf("observar_rotina", "ajustar_ambiente", "planejar_pausa"),
            "ambos" to listOf("mapear_contextos", "preparar_alternativas", "montar_plano"))
        ids.forEach { (tema, etapas) ->
            val trilha = f.catalogo.obter(tema)
            assertEquals("trilha_transformacao", trilha.tipoJornada)
            assertEquals(1, trilha.versaoTrilha)
            assertEquals(etapas, trilha.etapas.map { it.id })
            assertEquals(150, trilha.etapas.sumOf { it.xpRecompensa })
            trilha.etapas.forEach { etapa ->
                assertEquals(45, etapa.duracaoSegundos)
                assertEquals(2, etapa.tarefas.size)
                assertTrue(etapa.tarefas.none { it.marcada })
            }
        }
        assertEquals("Deixe uma garrafa de água ao alcance.",
            f.catalogo.obter("alcool").etapas.first().tarefas.last().texto)
    }

    @Test
    fun fluxoCompletoDasTresTrilhasRepeteUltimoPutEImpedeReinicio() {
        listOf("alcool", "pornografia", "ambos").forEach { tema ->
            val f = JornadaFixture()
            var estado = f.service.iniciar("uid-a", IniciarJornadaDTO(tema))
            assertEquals(0, estado.progresso)
            assertEquals(0, estado.xp)
            assertEquals(1, estado.faseAtual)
            val trilha = f.catalogo.obter(tema)
            trilha.etapas.forEachIndexed { indice, etapa ->
                estado = f.service.concluir("uid-a", estado.id, etapa.id,
                    ConcluirEtapaDTO(listOf(etapa.tarefas.first().id)))
                assertEquals(listOf(33, 67, 100)[indice], estado.progresso)
                assertEquals((indice + 1) * 50, estado.xp)
                assertEquals(listOf(2, 3, null)[indice], estado.faseAtual)
            }
            assertEquals("concluida", estado.status)
            assertNull(estado.faseAtual)
            val ultima = trilha.etapas.last()
            assertEquals(estado, f.service.concluir("uid-a", estado.id, ultima.id,
                ConcluirEtapaDTO(listOf(ultima.tarefas.last().id))))
            assertEquals(estado, f.service.atual("uid-a"))
            val detalhe = f.service.etapa("uid-a", estado.id, ultima.id)
            assertEquals(listOf(true, false), detalhe.tarefas.map { it.marcada })
            val erro = assertFailsWith<JornadaException> {
                f.service.iniciar("uid-a", IniciarJornadaDTO(if (tema == "ambos") "alcool" else "ambos"))
            }
            assertEquals(409, erro.httpStatus)
            assertEquals("REINICIO_INDISPONIVEL", erro.codigo)
            assertEquals("Sua jornada já foi concluída. Você pode consultá-la em Minha jornada.", erro.message)
            assertEquals(1, f.jornadas.dados.size)
        }
    }

    @Test
    fun jornadaAtivaImpedeNovoPostParaQualquerTema() {
        val f = JornadaFixture()
        val original = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        listOf("alcool", "pornografia", "ambos").forEach { tema ->
            val erro = assertFailsWith<JornadaException> { f.service.iniciar("uid-a", IniciarJornadaDTO(tema)) }
            assertEquals("JORNADA_ATIVA_EXISTENTE", erro.codigo)
        }
        assertEquals(original, f.service.atual("uid-a"))
    }

    @Test
    fun perfilEIdentidadeSaoVerificadosAntesDosDadosDaJornada() {
        val f = JornadaFixture()
        assertEquals(401, assertFailsWith<JornadaException> { f.service.atual(null) }.httpStatus)
        val erro = assertFailsWith<JornadaException> {
            f.service.concluir("uid-sem-perfil", "id-inexistente", "etapa-futura", ConcluirEtapaDTO(emptyList()))
        }
        assertEquals(404, erro.httpStatus)
        assertEquals("PERFIL_NAO_ENCONTRADO", erro.codigo)
        assertEquals("Conclua seu cadastro para iniciar ou acessar sua jornada.", erro.message)
    }

    @Test
    fun outroUsuarioNaoConsultaNemModificaJornadaAlheia() {
        val f = JornadaFixture()
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        val consulta = assertFailsWith<JornadaException> { f.service.etapa("uid-b", estado.id, "simulador_social") }
        val alteracao = assertFailsWith<JornadaException> {
            f.service.concluir("uid-b", estado.id, "simulador_social", ConcluirEtapaDTO(listOf("escolher_bebida")))
        }
        assertEquals(404, consulta.httpStatus)
        assertEquals("JORNADA_NAO_ENCONTRADA", alteracao.codigo)
        assertEquals(estado, f.service.atual("uid-a"))
        assertEquals(404, assertFailsWith<JornadaException> { f.service.atual("uid-b") }.httpStatus)
    }

    @Test
    fun inexistenteRetorna404EOrdemSoEVerificadaDepoisDaEtapaExistir() {
        val f = JornadaFixture()
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        assertEquals(404, assertFailsWith<JornadaException> {
            f.service.etapa("uid-a", ObjectId().toHexString(), "barreira_atrito")
        }.httpStatus)
        assertEquals(404, assertFailsWith<JornadaException> {
            f.service.concluir("uid-a", estado.id, "nao-existe", ConcluirEtapaDTO(emptyList()))
        }.httpStatus)
        val erro = assertFailsWith<JornadaException> {
            f.service.concluir("uid-a", estado.id, "simulador_social", ConcluirEtapaDTO(listOf("escolher_bebida")))
        }
        assertEquals(409, erro.httpStatus)
        assertEquals("ETAPA_FORA_DE_ORDEM", erro.codigo)
        assertEquals("Conclua a etapa atual antes de avançar.", erro.message)
    }

    @Test
    fun entradasInvalidasNaoAlteramEstado() {
        val f = JornadaFixture()
        assertEquals(400, assertFailsWith<JornadaException> {
            f.service.iniciar("uid-a", IniciarJornadaDTO("invalido"))
        }.httpStatus)
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        listOf(emptyList(), listOf("tarefa-inexistente"), listOf("guardar_bebida", "escolher_bebida")).forEach { tarefas ->
            assertEquals(400, assertFailsWith<JornadaException> {
                f.service.concluir("uid-a", estado.id, "barreira_atrito", ConcluirEtapaDTO(tarefas))
            }.httpStatus)
            assertEquals(estado, f.service.atual("uid-a"))
        }
    }

    @Test
    fun marcacaoDuplicadaEReplayNaoGeramXpNemAlteramSelecaoOriginal() {
        val f = JornadaFixture()
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        val concluida = f.service.concluir("uid-a", estado.id, "barreira_atrito",
            ConcluirEtapaDTO(listOf("guardar_bebida", "guardar_bebida")))
        assertEquals(50, concluida.xp)
        assertEquals(concluida, f.service.concluir("uid-a", estado.id, "barreira_atrito",
            ConcluirEtapaDTO(listOf("preparar_agua"))))
        assertEquals(listOf(true, false), f.service.etapa("uid-a", estado.id, "barreira_atrito").tarefas.map { it.marcada })
    }

    @Test
    fun concorrenciaNaoDuplicaCriacaoNemRecompensa() {
        val f = JornadaFixture()
        val executor = Executors.newFixedThreadPool(8)
        try {
            val criacoes = executor.invokeAll((1..24).map { Callable {
                runCatching { f.service.iniciar("uid-a", IniciarJornadaDTO("ambos")) }
            } }).map { it.get() }
            assertEquals(1, criacoes.count { it.isSuccess })
            assertEquals(1, f.jornadas.dados.size)
            val estado = f.service.atual("uid-a")
            val respostas = executor.invokeAll((1..24).map { Callable {
                f.service.concluir("uid-a", estado.id, "mapear_contextos", ConcluirEtapaDTO(listOf("situacao_alcool")))
            } }).map { it.get() }
            assertTrue(respostas.all { it.xp == 50 && it.progresso == 33 })
            assertEquals(50, f.service.atual("uid-a").xp)
        } finally { executor.shutdownNow() }
    }

    @Test
    fun normalizacaoPreservaCamposEtapasEIdDeDocumentoAntigo() {
        val f = JornadaFixture()
        val antiga = Jornada("id-antigo-nao-objectid", "tipo-antigo", "alcool", "Nome histórico",
            "Descrição histórica", 50, "em_andamento", Date(0), f.usuarioId,
            listOf(Etapa("Barreira de Atrito", "Descrição preservada", true),
                Etapa("Etapa histórica sem correspondência", "Não sobrescrever", false)))
        f.jornadas.dados[requireNotNull(antiga.id)] = antiga
        val dto = f.service.atual("uid-a")
        assertEquals("id-antigo-nao-objectid", dto.id)
        assertEquals("tipo-antigo", dto.tipoJornada)
        assertEquals("Nome histórico", dto.nome)
        assertEquals("Descrição histórica", dto.descricao)
        assertEquals(2, dto.etapas.size)
        assertEquals("Descrição preservada", dto.etapas[0].descricao)
        assertEquals("Etapa histórica sem correspondência", dto.etapas[1].nome)
        assertEquals(0, dto.xp)
        assertEquals(antiga, f.jornadas.dados[antiga.id])
        assertEquals("Não sobrescrever", f.service.etapa("uid-a", dto.id, "legado-e2").descricao)
        assertEquals("REINICIO_INDISPONIVEL", assertFailsWith<JornadaException> {
            f.jornadas.dados[dto.id] = antiga.copy(status = "concluida")
            f.service.iniciar("uid-a", IniciarJornadaDTO("ambos"))
        }.codigo)
    }
}
