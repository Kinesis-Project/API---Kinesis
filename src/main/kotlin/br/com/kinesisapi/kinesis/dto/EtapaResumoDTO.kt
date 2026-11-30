package br.com.kinesisapi.kinesis.dto

data class EtapaResumoDTO(
    val id: String,
    val ordem: Int,
    val nome: String,
    val descricao: String,
    val concluida: Boolean
)
