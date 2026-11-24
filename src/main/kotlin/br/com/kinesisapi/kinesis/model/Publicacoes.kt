package br.com.kinesisapi.kinesis.model

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.time.Instant

@Document(collection = "publicacoes")
data class Publicacoes(
    @Id
    val id: String? = null,
    val texto: String,
    val dataCriacao: Instant,
    val status: String,
    val usuarioId: ObjectId,
    val apoios: Int = 0,
    // IDs de quem apoiou: evita apoio duplicado. Uso interno, nunca sai na resposta da API.
    val apoiadores: Set<ObjectId> = emptySet(),
)

object StatusPublicacao {
    const val ATIVA = "ativa"
    const val REMOVIDA = "removida"
}
