package br.com.kinesisapi.kinesis.model;

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.time.Instant

@Document(collection = "comentarios")
data class Comentarios(
    @Id
    val  id:String?=null,
    val publicacaoId: ObjectId,
    val usuarioId: ObjectId,
    val texto: String,
    val dataCriacao: Instant,
    val status: String,
    val dataEdicao: Instant? = null,
)

object StatusComentario {
    const val ATIVO = "ativo"
    const val REMOVIDO = "removido"
}
