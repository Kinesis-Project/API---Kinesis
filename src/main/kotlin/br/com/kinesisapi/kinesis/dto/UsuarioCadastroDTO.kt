
package br.com.kinesisapi.kinesis.dto

data class UsuarioCadastroDTO(
    val nome: String,
    val apelido: String,
    val email: String,
    val nascimento: String,
    val temaJornada: String,
    val tipoPerfil: String
)

