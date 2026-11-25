package br.com.kinesisapi.kinesis.dto

import com.fasterxml.jackson.annotation.JsonInclude

data class JornadaAtualDTO(
    val id: String,
    val tipoJornada: String,
    val tema: String,
    val nome: String,
    val descricao: String,
    val progresso: Int,
    val status: String,
    val dataInicio: String,
    val xp: Int,
    @get:JsonInclude(JsonInclude.Include.ALWAYS)
    val faseAtual: Int?,
    val etapas: List<EtapaResumoDTO>
)
