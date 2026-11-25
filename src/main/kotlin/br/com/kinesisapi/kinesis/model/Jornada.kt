package br.com.kinesisapi.kinesis.model

import org.bson.types.ObjectId
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.annotation.Id
import org.springframework.data.annotation.TypeAlias
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "jornadas")
@TypeAlias("br.com.kinesisapi.kinesis.model.jornadas")
data class Jornada(
    @Id val id: String? = null,
    val tipoJornada: String,
    val tema: String,
    val nome: String,
    val descricao: String,
    val progresso: Int,
    val status: String,
    val dataInicio: Date,
    val usuarioId: ObjectId,
    val etapas: List<Etapa> = emptyList(),
    val versaoTrilha: Int = 1,
    val xp: Int = 0
)

data class Etapa(
    val nome: String,
    val descricao: String,
    @param:Value("#root['status'] ?: #root['concluida'] ?: false")
    val status: Boolean = false,
    val id: String = "",
    val ordem: Int = 0,
    val duracaoSegundos: Int = 0,
    val xpRecompensa: Int = 50,
    val tarefas: List<Tarefa> = emptyList()
)

data class Tarefa(val id: String, val texto: String, val marcada: Boolean = false)
