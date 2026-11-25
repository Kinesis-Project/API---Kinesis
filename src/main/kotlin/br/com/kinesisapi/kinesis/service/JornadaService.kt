package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.dto.*
import br.com.kinesisapi.kinesis.exception.JornadaException
import br.com.kinesisapi.kinesis.model.*
import br.com.kinesisapi.kinesis.repository.JornadaRepository
import br.com.kinesisapi.kinesis.repository.UsuarioRepository
import org.bson.types.ObjectId
import org.springframework.stereotype.Service
import java.time.ZoneOffset
import java.util.Date
import kotlin.math.roundToInt

@Service
class JornadaService(
    private val jornadas: JornadaRepository,
    private val usuarios: UsuarioRepository,
    private val catalogo: JornadaCatalogo
) {
    fun iniciar(uid: String?, entrada: IniciarJornadaDTO): JornadaAtualDTO {
        val usuarioId = resolverUsuario(uid)
        val trilha = catalogo.obter(entrada.tema)
        jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(usuarioId)?.let { impedirReinicio(it) }
        val jornada = Jornada(
            tipoJornada = trilha.tipoJornada, tema = trilha.tema, nome = trilha.nome,
            descricao = trilha.descricao, progresso = 0, status = "em_andamento",
            dataInicio = Date(), usuarioId = usuarioId, etapas = trilha.etapas,
            versaoTrilha = trilha.versaoTrilha, xp = 0
        )
        if (!jornadas.inserirSeAusente(jornada)) {
            jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(usuarioId)?.let { impedirReinicio(it) }
            error("Não foi possível recuperar a jornada existente.")
        }
        return dto(jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(usuarioId)
            ?: error("Não foi possível recuperar a jornada criada."))
    }

    fun atual(uid: String?): JornadaAtualDTO {
        val usuarioId = resolverUsuario(uid)
        return dto(jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(usuarioId) ?: naoEncontrada())
    }

    fun etapa(uid: String?, id: String, etapaId: String): EtapaDetalheDTO {
        val usuarioId = resolverUsuario(uid)
        validarId(id)
        val jornada = normalizar(jornadas.findByIdAndUsuarioId(id, usuarioId) ?: naoEncontrada())
        val etapa = jornada.etapas.firstOrNull { it.id == etapaId } ?: naoEncontrada()
        return EtapaDetalheDTO(etapa.id, etapa.ordem, etapa.nome, etapa.descricao,
            etapa.duracaoSegundos, etapa.xpRecompensa, etapa.status,
            etapa.tarefas.map { TarefaDTO(it.id, it.texto, it.marcada) })
    }

    fun concluir(uid: String?, id: String, etapaId: String, entrada: ConcluirEtapaDTO): JornadaAtualDTO {
        val usuarioId = resolverUsuario(uid)
        validarId(id)
        val atualizada = jornadas.atualizarComControle(id, usuarioId) { armazenada ->
            val jornada = normalizar(armazenada)
            val etapa = jornada.etapas.firstOrNull { it.id == etapaId } ?: naoEncontrada()
            if (etapa.status || jornada.status.equals("concluida", true)) return@atualizarComControle armazenada
            val atual = jornada.etapas.firstOrNull { !it.status }
            if (atual?.id != etapa.id) throw JornadaException(409, "ETAPA_FORA_DE_ORDEM",
                "Conclua a etapa atual antes de avançar.")
            val selecionadas = entrada.tarefasMarcadas.toSet()
            if (selecionadas.isEmpty() || selecionadas.any { idTarefa ->
                    etapa.tarefas.none { it.id == idTarefa }
                }) throw JornadaException(400, "DADOS_INVALIDOS", "Informe ao menos uma tarefa válida da etapa.")
            val etapas = jornada.etapas.map { item ->
                if (item.id == etapaId) item.copy(status = true,
                    tarefas = item.tarefas.map { it.copy(marcada = it.id in selecionadas) }) else item
            }
            jornada.copy(etapas = etapas, xp = jornada.xp + etapa.xpRecompensa,
                progresso = progresso(etapas), status = if (etapas.all { it.status }) "concluida" else "em_andamento")
        } ?: naoEncontrada()
        return dto(atualizada)
    }

    private fun resolverUsuario(uid: String?): ObjectId {
        if (uid.isNullOrBlank()) throw JornadaException(401, "NAO_AUTENTICADO", "Autenticação necessária.")
        val id = usuarios.findByFirebaseUid(uid)?.id
        if (id == null || !ObjectId.isValid(id)) throw JornadaException(404, "PERFIL_NAO_ENCONTRADO",
            "Conclua seu cadastro para iniciar ou acessar sua jornada.")
        return ObjectId(id)
    }

    private fun validarId(id: String) {
        if (id.isBlank()) throw JornadaException(400, "DADOS_INVALIDOS", "ID de jornada inválido.")
    }

    private fun impedirReinicio(jornada: Jornada): Nothing {
        if (jornada.status.equals("concluida", ignoreCase = true) ||
            (jornada.etapas.isNotEmpty() && jornada.etapas.all { it.status })) {
            throw JornadaException(409, "REINICIO_INDISPONIVEL",
                "Sua jornada já foi concluída. Você pode consultá-la em Minha jornada.")
        }
        throw JornadaException(409, "JORNADA_ATIVA_EXISTENTE", "Você já possui uma jornada ativa.")
    }

    internal fun normalizar(jornada: Jornada): Jornada {
        val trilha = catalogo.buscar(jornada.tema, jornada.versaoTrilha)
        val etapas = jornada.etapas.mapIndexed { indice, etapa ->
            val referencia = trilha?.etapas?.firstOrNull {
                (etapa.id.isNotBlank() && it.id == etapa.id) || it.nome == etapa.nome
            }
            etapa.copy(
                id = etapa.id.ifBlank { referencia?.id ?: "legado-e${indice + 1}" },
                ordem = etapa.ordem.takeIf { it > 0 } ?: (indice + 1),
                duracaoSegundos = if (etapa.id.isBlank()) referencia?.duracaoSegundos ?: etapa.duracaoSegundos else etapa.duracaoSegundos,
                tarefas = if (etapa.tarefas.isEmpty()) referencia?.tarefas ?: emptyList() else etapa.tarefas
            )
        }.sortedBy { it.ordem }
        return jornada.copy(etapas = etapas)
    }

    private fun dto(armazenada: Jornada): JornadaAtualDTO {
        val jornada = normalizar(armazenada)
        val concluida = jornada.status.equals("concluida", true) ||
            (jornada.etapas.isNotEmpty() && jornada.etapas.all { it.status })
        return JornadaAtualDTO(
            requireNotNull(jornada.id), jornada.tipoJornada, jornada.tema, jornada.nome, jornada.descricao,
            if (concluida) 100 else progresso(jornada.etapas),
            if (concluida) "concluida" else "em_andamento",
            jornada.dataInicio.toInstant().atZone(ZoneOffset.UTC).toLocalDate().toString(), jornada.xp,
            if (concluida) null else jornada.etapas.firstOrNull { !it.status }?.ordem,
            jornada.etapas.map { EtapaResumoDTO(it.id, it.ordem, it.nome, it.descricao, it.status) }
        )
    }

    private fun progresso(etapas: List<Etapa>): Int =
        if (etapas.isEmpty()) 0 else (etapas.count { it.status } * 100.0 / etapas.size).roundToInt()

    private fun naoEncontrada(): Nothing =
        throw JornadaException(404, "JORNADA_NAO_ENCONTRADA", "Jornada não encontrada.")
}
