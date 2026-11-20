package br.com.kinesisapi.kinesis.model;

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "comentarios")
data class Comentarios(
    @Id
    val  id:String?=null,
    val publicacaoId: ObjectId,
    val usuarioId: ObjectId,
    val texto: String,
    val dataCriacao: Date,
    val status: String
)