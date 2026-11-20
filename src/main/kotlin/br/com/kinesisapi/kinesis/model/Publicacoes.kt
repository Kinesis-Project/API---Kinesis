package br.com.kinesisapi.kinesis.model

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
@Document(collection = "publicacoes")
data class Publicacoes(
    @Id
    val id: String? = null,
    val texto: String,
    val dataCriacao: String,
    val status: String,
    val usuarioId: ObjectId,
    val apoios: Int,
)