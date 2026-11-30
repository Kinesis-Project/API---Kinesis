package br.com.kinesisapi.kinesis.model

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "checkins")
data class Chekins(
    @Id
    val id:String? = null,
    val usuarioId: ObjectId,
    val intensidade: Int,
    val observacao: String,
    val dataRegistro: Date,
    val jornadaId: String? = null
)