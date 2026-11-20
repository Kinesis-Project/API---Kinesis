package br.com.kinesisapi.kinesis.model;

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "diario_bordo")
data class Diario_bordo(
    @Id
    val id: String? =null,
    val titulo: String,
    val privado: Boolean,
    val registro: Date,
    val usuarioId: ObjectId
)