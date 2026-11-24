package br.com.kinesisapi.kinesis.model

import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.core.mapping.Document
import java.util.Date

@Document(collection = "usuarios")
data class Usuario(
    @Id
    val id: String? = null,
    val nome: String,
    val nascimento: Date,
    val temaJornada: String,
    val tipoPerfil: String,
    val apelido: String,
    val email: String,
    val dataCadastro: String,
    val preferencias: Preferencias,
    val firebaseUid: String? = null
)

data class Preferencias(
    var notificacoes: Boolean,
    var tema: String
)
