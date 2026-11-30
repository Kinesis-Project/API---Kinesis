package br.com.kinesisapi.kinesis.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

const val COMENTARIO_MAX_CARACTERES = 500

/**
 * Entrada para criar ou editar um comentário. Aceita só o texto: autor,
 * publicação, datas e status são definidos pelo servidor.
 */
data class SalvarComentarioRequest(
    @field:NotBlank(message = "O texto do comentário é obrigatório.")
    @field:Size(max = COMENTARIO_MAX_CARACTERES, message = "O comentário deve ter no máximo $COMENTARIO_MAX_CARACTERES caracteres.")
    val texto: String?,
)

/**
 * Saída pública de um comentário. Do autor, expõe somente o apelido.
 * - minha: o comentário é de quem está pedindo (pode editar).
 * - podeRemover: quem está pedindo é o autor do comentário ou o autor da publicação.
 */
data class ComentarioResponse(
    val id: String,
    val publicacaoId: String,
    val texto: String,
    val autor: String,
    val dataCriacao: Instant,
    val editado: Boolean,
    val minha: Boolean,
    val podeRemover: Boolean,
)
