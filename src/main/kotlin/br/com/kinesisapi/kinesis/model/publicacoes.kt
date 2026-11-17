package br.com.kinesisapi.kinesis.model

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
@Document(collection = "publicacoes")
data class publicacoes(
    @Id
    val id: String? = null,
    val texto: String,
    val dataCriacao: String,
    val status: String,
    val apoios: Int,
)