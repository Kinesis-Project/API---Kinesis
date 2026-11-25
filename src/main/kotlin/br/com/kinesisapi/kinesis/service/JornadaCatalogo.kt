package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.exception.JornadaException
import br.com.kinesisapi.kinesis.model.Etapa
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper

data class TrilhaCatalogo(
    val tema: String,
    val nome: String,
    val descricao: String,
    val tipoJornada: String,
    val versaoTrilha: Int,
    val etapas: List<Etapa>
)

@Component
class JornadaCatalogo(mapper: JsonMapper) {
    private val trilhas = listOf("alcool", "pornografia", "ambos").associateWith { tema ->
        val trilha = ClassPathResource("trilhas/$tema-v1.json").inputStream.use {
            mapper.readValue(it, TrilhaCatalogo::class.java)
        }
        require(trilha.tema == tema && trilha.versaoTrilha == 1)
        require(trilha.etapas.map { it.ordem } == listOf(1, 2, 3, 4))
        require(trilha.etapas.map { it.id }.distinct().size == 4)
        require(trilha.etapas.all { etapa ->
            etapa.duracaoSegundos == 604800 && etapa.xpRecompensa == 50 &&
                etapa.tarefas.size == 3 && etapa.tarefas.map { it.id }.distinct().size == 3 &&
                etapa.tarefas.none { it.marcada }
        })
        trilha
    }

    fun obter(tema: String): TrilhaCatalogo = trilhas[tema]
        ?: throw JornadaException(400, "DADOS_INVALIDOS", "Tema inválido.")

    fun buscar(tema: String, versao: Int): TrilhaCatalogo? =
        if (versao == 1) trilhas[tema] else null
}
