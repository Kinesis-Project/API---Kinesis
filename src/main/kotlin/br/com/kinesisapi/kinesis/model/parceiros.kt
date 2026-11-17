package br.com.kinesisapi.kinesis.model;

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "parceiros")
data class parceiros(
 @Id
    val id: String? = null,

    val nome: String,
    val tipoServico: String,
    val descricao: String,
    val modalidade: String,
    val ativo: Boolean,
    val plano: String,
    val dataCadastro: Date
)
