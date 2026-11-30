package br.com.kinesisapi.kinesis.dto.checkin

import br.com.kinesisapi.kinesis.service.CheckinErro
import com.fasterxml.jackson.annotation.JsonInclude
import tools.jackson.databind.JsonNode

// A árvore JSON mantém o tipo original do token, sem coerção de decimal, texto ou null.
data class CheckinEntrada(val intensidade: Int, val observacao: String) {
    companion object {
        fun ler(json: JsonNode): CheckinEntrada {
            if (!json.isObject || json.size() != (if (json.has("intensidade")) 1 else 0) +
                (if (json.has("observacao")) 1 else 0)) throw CheckinErro.dadosInvalidos()
            val intensidade = json["intensidade"]
            if (intensidade == null || !intensidade.isIntegralNumber ||
                !intensidade.canConvertToInt() || intensidade.intValue() !in 0..10) throw CheckinErro.dadosInvalidos()
            val observacao = json["observacao"]
            if (observacao != null && !observacao.isNull && !observacao.isString) throw CheckinErro.dadosInvalidos()
            val texto = if (observacao == null || observacao.isNull) "" else observacao.asString().trim()
            if (texto.codePointCount(0, texto.length) > 500) throw CheckinErro.dadosInvalidos()
            return CheckinEntrada(intensidade.intValue(), texto)
        }
    }
}

@JsonInclude(JsonInclude.Include.ALWAYS)
data class CheckinRegistro(val id: String, val intensidade: Int, val observacao: String,
    val dataRegistro: String, val jornadaId: String?)

data class CheckinPagina(val itens: List<CheckinRegistro>, val page: Int, val size: Int, val temProxima: Boolean)
data class CheckinErroResposta(val erro: String, val codigo: String)
