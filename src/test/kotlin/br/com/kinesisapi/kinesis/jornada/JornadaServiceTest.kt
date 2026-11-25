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
    fun catalogoContemQuatroEtapasTresTarefasESeteDiasNosTresTemas() {
        val f = JornadaFixture()
        listOf("alcool", "pornografia", "ambos").forEach { tema ->
            val trilha = f.catalogo.obter(tema)
            assertEquals("trilha_transformacao", trilha.tipoJornada)
            assertEquals(1, trilha.versaoTrilha)
            assertEquals((1..4).map { "$tema-e${it.toString().padStart(2, '0')}" }, trilha.etapas.map { it.id })
            assertEquals(listOf("Reconhecer", "Construir apoio", "Praticar alternativas", "Continuar"), trilha.etapas.map { it.nome })
            assertEquals(200, trilha.etapas.sumOf { it.xpRecompensa })
            trilha.etapas.forEach { etapa ->
                assertEquals(7 * 24 * 60 * 60, etapa.duracaoSegundos)
                assertEquals((1..3).map { "${etapa.id}-t${it.toString().padStart(2, '0')}" }, etapa.tarefas.map { it.id })
                assertTrue(etapa.tarefas.none { it.marcada })
            }
        }
    }

    @Test
    fun fluxoCompletoMantemFaseQuatroPermiteNovaJornadaEPreservaHistorico() {
        listOf("alcool", "pornografia", "ambos").forEach { tema ->
            val f = JornadaFixture()
            var estado = f.service.iniciar("uid-a", IniciarJornadaDTO(tema))
            val idAnterior = estado.id
            assertEquals(0, estado.progresso)
            assertEquals(0, estado.xp)
            assertEquals(1, estado.faseAtual)
            f.catalogo.obter(tema).etapas.forEachIndexed { indice, etapa ->
                estado = f.service.concluir("uid-a", estado.id, etapa.id,
                    ConcluirEtapaDTO(etapa.tarefas.map { it.id }))
                assertEquals((indice + 1) * 25, estado.progresso)
                assertEquals((indice + 1) * 50, estado.xp)
                assertEquals(minOf(indice + 2, 4), estado.faseAtual)
            }
            assertEquals("concluida", estado.status)
            assertEquals(4, estado.faseAtual)
            assertEquals(estado, f.service.concluir("uid-a", estado.id, "$tema-e04", ConcluirEtapaDTO(emptyList())))
            assertEquals(estado, f.service.atual("uid-a"))
            val historico = f.jornadas.dados[idAnterior]
            val nova = f.service.iniciar("uid-a", IniciarJornadaDTO(if (tema == "ambos") "alcool" else "ambos"))
            assertNotEquals(idAnterior, nova.id)
            assertEquals(0, nova.xp)
            assertEquals(0, nova.progresso)
            assertEquals(1, nova.faseAtual)
            assertEquals("em_andamento", nova.status)
            assertEquals(nova, f.service.atual("uid-a"))
            assertEquals(historico, f.jornadas.dados[idAnterior])
            assertTrue(f.service.etapa("uid-a", idAnterior, "$tema-e04").concluida)
            assertEquals(2, f.jornadas.dados.size)
        }
    }

    @Test
    fun jornadaAtivaImpedeNovoPostParaQualquerTema() {
        val f = JornadaFixture()
        val original = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        listOf("alcool", "pornografia", "ambos").forEach { tema ->
            val erro = assertFailsWith<JornadaException> { f.service.iniciar("uid-a", IniciarJornadaDTO(tema)) }
            assertEquals("JORNADA_ATIVA_EXISTENTE", erro.codigo)
            assertEquals(409, erro.httpStatus)
        }
        assertEquals(original, f.service.atual("uid-a"))
    }

    @Test
    fun perfilEIdentidadeSaoVerificadosAntesDaJornada() {
        val f = JornadaFixture()
        assertEquals(401, assertFailsWith<JornadaException> { f.service.atual(null) }.httpStatus)
        val erro = assertFailsWith<JornadaException> {
            f.service.concluir("uid-sem-perfil", "id-inexistente", "etapa-futura", ConcluirEtapaDTO(emptyList()))
        }
        assertEquals(404, erro.httpStatus)
        assertEquals("PERFIL_NAO_ENCONTRADO", erro.codigo)
    }

    @Test
    fun outroUsuarioNaoConsultaNemModificaJornadaAlheia() {
        val f = JornadaFixture()
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        val consulta = assertFailsWith<JornadaException> { f.service.etapa("uid-b", estado.id, "alcool-e02") }
        val alteracao = assertFailsWith<JornadaException> {
            f.service.concluir("uid-b", estado.id, "alcool-e02", ConcluirEtapaDTO(listOf("alcool-e02-t01")))
        }
        assertEquals(404, consulta.httpStatus)
        assertEquals("JORNADA_NAO_ENCONTRADA", alteracao.codigo)
        assertEquals(estado, f.service.atual("uid-a"))
        assertEquals(404, assertFailsWith<JornadaException> { f.service.atual("uid-b") }.httpStatus)
    }

    @Test
    fun inexistenteRetorna404AntesDeVerificarOrdem() {
        val f = JornadaFixture()
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        assertEquals(404, assertFailsWith<JornadaException> {
            f.service.etapa("uid-a", ObjectId().toHexString(), "alcool-e01")
        }.httpStatus)
        assertEquals(404, assertFailsWith<JornadaException> {
            f.service.concluir("uid-a", estado.id, "nao-existe", ConcluirEtapaDTO(emptyList()))
        }.httpStatus)
        val erro = assertFailsWith<JornadaException> {
            f.service.concluir("uid-a", estado.id, "alcool-e02", ConcluirEtapaDTO(listOf("alcool-e02-t01")))
        }
        assertEquals(409, erro.httpStatus)
        assertEquals("ETAPA_FORA_DE_ORDEM", erro.codigo)
    }

    @Test
    fun entradasInvalidasNaoAlteramEstado() {
        val f = JornadaFixture()
        assertEquals(400, assertFailsWith<JornadaException> {
            f.service.iniciar("uid-a", IniciarJornadaDTO("invalido"))
        }.httpStatus)
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        listOf(listOf("tarefa-inexistente"), listOf("alcool-e01-t01", "alcool-e02-t01")).forEach { tarefas ->
            assertEquals(400, assertFailsWith<JornadaException> {
                f.service.concluir("uid-a", estado.id, "alcool-e01", ConcluirEtapaDTO(tarefas))
            }.httpStatus)
            assertEquals(estado, f.service.atual("uid-a"))
        }
    }

    @Test
    fun marcacoesSaoCumulativasEPersistemNo409SemXpParcial() {
        val f = JornadaFixture()
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        fun parcial(vararg ids: String) = assertFailsWith<JornadaException> {
            f.service.concluir("uid-a", estado.id, "alcool-e01", ConcluirEtapaDTO(ids.toList()))
        }
        assertEquals("TAREFAS_PENDENTES", parcial().codigo)
        assertEquals(409, parcial("alcool-e01-t01", "alcool-e01-t01").httpStatus)
        assertEquals(listOf(true, false, false), f.service.etapa("uid-a", estado.id, "alcool-e01").tarefas.map { it.marcada })
        assertEquals(0, f.service.atual("uid-a").xp)
        assertEquals(0, f.service.atual("uid-a").progresso)
        assertEquals(409, parcial("alcool-e01-t02").httpStatus)
        assertEquals(listOf(true, true, false), f.service.etapa("uid-a", estado.id, "alcool-e01").tarefas.map { it.marcada })
        val concluida = f.service.concluir("uid-a", estado.id, "alcool-e01", ConcluirEtapaDTO(listOf("alcool-e01-t03")))
        assertEquals(50, concluida.xp)
        assertEquals(25, concluida.progresso)
        assertEquals(concluida, f.service.concluir("uid-a", estado.id, "alcool-e01", ConcluirEtapaDTO(emptyList())))
        assertTrue(f.service.etapa("uid-a", estado.id, "alcool-e01").tarefas.all { it.marcada })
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
            val tarefas = f.catalogo.obter("ambos").etapas.first().tarefas.map { it.id }
            val respostas = executor.invokeAll((1..24).map { Callable {
                f.service.concluir("uid-a", estado.id, "ambos-e01", ConcluirEtapaDTO(tarefas))
            } }).map { it.get() }
            assertTrue(respostas.all { it.xp == 50 && it.progresso == 25 })
        } finally { executor.shutdownNow() }
    }

    @Test
    fun marcacoesConcorrentesDiferentesSaoAcumuladasSemPerda() {
        val f = JornadaFixture()
        val estado = f.service.iniciar("uid-a", IniciarJornadaDTO("ambos"))
        val executor = Executors.newFixedThreadPool(3)
        try {
            executor.invokeAll((1..3).map { tarefa -> Callable {
                runCatching { f.service.concluir("uid-a", estado.id, "ambos-e01",
                    ConcluirEtapaDTO(listOf("ambos-e01-t0$tarefa"))) }
            } }).forEach { resposta ->
                resposta.get().exceptionOrNull()?.let { assertEquals("TAREFAS_PENDENTES", (it as JornadaException).codigo) }
            }
            assertTrue(f.service.etapa("uid-a", estado.id, "ambos-e01").tarefas.all { it.marcada })
            assertEquals(50, f.service.atual("uid-a").xp)
        } finally { executor.shutdownNow() }
    }

    @Test
    fun legadoSemCorrespondenciaPreservaTextosEConclusoesEPreencheFasesFaltantes() {
        val f = JornadaFixture()
        val antiga = Jornada("id-antigo-nao-objectid", "tipo-antigo", "alcool", "Nome histórico",
            "Descrição histórica", 50, "em_andamento", Date(0), f.usuarioId,
            listOf(Etapa("Etapa histórica A", "Descrição preservada", true),
                Etapa("Etapa histórica B", "Não sobrescrever", false)))
        f.jornadas.dados[requireNotNull(antiga.id)] = antiga
        val dto = f.service.atual("uid-a")
        assertEquals(antiga.id, dto.id)
        assertEquals("tipo-antigo", dto.tipoJornada)
        assertEquals("Nome histórico", dto.nome)
        assertEquals("Descrição histórica", dto.descricao)
        assertEquals(4, dto.etapas.size)
        assertEquals("Descrição preservada", dto.etapas[0].descricao)
        assertTrue(dto.etapas[0].concluida)
        assertEquals("Etapa histórica B", dto.etapas[1].nome)
        assertEquals(25, dto.progresso)
        assertEquals(0, dto.xp)
        assertEquals(antiga, f.jornadas.dados[antiga.id])
        val detalhe = f.service.etapa("uid-a", dto.id, "legado-e2")
        assertEquals("Não sobrescrever", detalhe.descricao)
        assertEquals(3, detalhe.tarefas.size)
        assertEquals(604800, detalhe.duracaoSegundos)
        val avancada = f.service.concluir("uid-a", dto.id, detalhe.id,
            ConcluirEtapaDTO(detalhe.tarefas.map { it.id }))
        assertEquals(50, avancada.progresso)
        assertEquals("Descrição preservada", avancada.etapas[0].descricao)
    }

    @Test
    fun criarOutraJornadaNaoReescreveStatusNemConteudoDeHistoricoJaConcluido() {
        val f = JornadaFixture()
        val antiga = Jornada("historico-legado", "tipo-historico", "alcool", "Nome histórico",
            "Descrição histórica", 100, "CONCLUIDA", Date(0), f.usuarioId,
            listOf(Etapa("Missão histórica", "Descrição preservada", true)), xp = 50)
        f.jornadas.dados[requireNotNull(antiga.id)] = antiga
        val nova = f.service.iniciar("uid-a", IniciarJornadaDTO("alcool"))
        assertEquals("em_andamento", nova.status)
        assertEquals(antiga, f.jornadas.dados[antiga.id])
    }
    @Test
    fun snapshotAnteriorEHistoricoConcluidoNaoSaoSubstituidosPeloCatalogoAtual() {
        val f = JornadaFixture()
        val antiga = Jornada("snapshot-antigo", "tipo-antigo", "alcool", "Nome histórico",
            "Descrição histórica", 100, "concluida", Date(0), f.usuarioId,
            listOf(Etapa("Missão histórica", "Conteúdo histórico", true, "missao-antiga", 1, 45, 50,
                listOf(Tarefa("tarefa-antiga", "Texto histórico", true)))), xp = 50)
        f.jornadas.dados[requireNotNull(antiga.id)] = antiga
        val dto = f.service.atual("uid-a")
        assertEquals(1, dto.etapas.size)
        assertEquals(4, dto.faseAtual)
        assertEquals(50, dto.xp)
        assertEquals("Texto histórico", f.service.etapa("uid-a", dto.id, "missao-antiga").tarefas.single().texto)
        val nova = f.service.iniciar("uid-a", IniciarJornadaDTO("ambos"))
        assertNotEquals(antiga.id, nova.id)
        assertEquals(antiga, f.jornadas.dados[antiga.id])
    }
}
