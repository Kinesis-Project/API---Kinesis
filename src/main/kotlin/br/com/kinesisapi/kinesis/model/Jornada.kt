package br.com.kinesisapi.kinesis.model;

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.annotation.TypeAlias
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "jornadas")
@TypeAlias("br.com.kinesisapi.kinesis.model.jornadas")
data class Jornada(
    @Id
    val id: String? = null,
    val tipoJornada: String,
    val tema: String,
    val nome: String,
    val descricao: String,
    val progresso: Int,
    val status: String,
    val dataInicio: Date,
    val usuarioId: ObjectId,
    val etapas: List<Etapa> = emptyList()
)
data class Etapa(
    val nome: String,
    val descricao: String,
    val status: Boolean
)