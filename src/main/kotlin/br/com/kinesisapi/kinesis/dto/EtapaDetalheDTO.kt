package br.com.kinesisapi.kinesis.dto

data class EtapaDetalheDTO(
    val id: String,
    val ordem: Int,
    val nome: String,
    val descricao: String,
    val duracaoSegundos: Int,
    val xpRecompensa: Int,
    val concluida: Boolean,
    val tarefas: List<TarefaDTO>
)
