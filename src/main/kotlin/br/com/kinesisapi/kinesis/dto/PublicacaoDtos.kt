package br.com.kinesisapi.kinesis.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

const val TEXTO_MAX_CARACTERES = 1000

/**
 * Entrada para criar ou editar uma publicação. Aceita só o texto: autor, datas, status e
 * apoios são definidos pelo servidor. Qualquer outro campo enviado (inclusive "status") é ignorado.
 */
data class CriarPublicacaoRequest(
    @field:NotBlank(message = "O texto da publicação é obrigatório.")
    @field:Size(max = TEXTO_MAX_CARACTERES, message = "O texto deve ter no máximo $TEXTO_MAX_CARACTERES caracteres.")
    val texto: String?,
)

/**
 * Saída pública de uma publicação. Do autor, expõe somente o apelido.
 * Nunca inclui usuarioId, nome, e-mail, nascimento, temaJornada nem a lista de apoiadores.
 */
data class PublicacaoResponse(
    val id: String,
    val texto: String,
    val autor: String,
    val apoios: Int,
    val dataCriacao: Instant,
    val editado: Boolean,
    val minha: Boolean,
    val apoiadaPorMim: Boolean,
)

data class PaginaResponse<T>(
    val itens: List<T>,
    val pagina: Int,
    val tamanho: Int,
    val totalItens: Long,
    val totalPaginas: Int,
)

/** Formato de erro alinhado ao módulo de Jornadas: mensagem legível + código estável para o app. */
data class ErroResponse(
    val erro: String,
    val codigo: String,
)
