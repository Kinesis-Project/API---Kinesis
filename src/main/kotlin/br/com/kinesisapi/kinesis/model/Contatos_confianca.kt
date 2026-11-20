package br.com.kinesisapi.kinesis.model;

import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "contatos_confianca")
data class Contatos_confianca(
    @Id
    val id: String? = null,
    val nome: String,
    val relacao: String,
    val telefone: String,
    val contatoVerificado: Boolean,
    val usuarioId: ObjectId,
    val dataCadastro: Date

)