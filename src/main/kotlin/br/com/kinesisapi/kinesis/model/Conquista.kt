package br.com.kinesisapi.kinesis.model;

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "conquista")
data class Conquista(
    @Id
    val id: String? = null,
    val codigo: String,
    val titulo: String,
    val descricao: String,
    val usuarioId: ObjectId,
    val dataDesbloqueio: Date
)