package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.dto.COMENTARIO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.dto.ComentarioResponse
import br.com.kinesisapi.kinesis.dto.PaginaResponse
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ComentarioNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.ConteudoInvalidoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.model.Comentarios
import br.com.kinesisapi.kinesis.model.Publicacoes
import br.com.kinesisapi.kinesis.model.StatusComentario
import br.com.kinesisapi.kinesis.model.StatusPublicacao
import br.com.kinesisapi.kinesis.repository.Comentarios_repository
import br.com.kinesisapi.kinesis.repository.Publicacoes_repository
import org.bson.types.ObjectId
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant

/**
 * Regras dos comentários (identidade sempre do token Firebase, via UsuarioLeitura):
 * - só é possível comentar, listar, editar ou remover comentários de publicações ATIVAS.
 *   Quando a publicação é removida, os comentários dela deixam de aparecer (decisão do PO);
 * - só o autor do comentário pode editá-lo;
 * - o autor do comentário OU o autor da publicação podem removê-lo (exclusão lógica).
 */
@Service
class ComentarioService(
    private val comentariosRepository: Comentarios_repository,
    private val publicacoesRepository: Publicacoes_repository,
    private val usuarioLeitura: UsuarioLeitura,
    private val clock: Clock = Clock.systemUTC(),
) {

    companion object {
        const val TAMANHO_PAGINA_MAXIMO = 50
    }

    fun criar(firebaseUid: String?, publicacaoId: String, texto: String?): ComentarioResponse {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val publicacao = buscarPublicacaoAtiva(publicacaoId)
        val textoLimpo = validarTexto(texto)

        val comentario = comentariosRepository.save(
            Comentarios(
                publicacaoId = ObjectId(requireNotNull(publicacao.id)),
                usuarioId = usuarioId,
                texto = textoLimpo,
                dataCriacao = Instant.now(clock),
                status = StatusComentario.ATIVO,
            )
        )
        return paraResposta(comentario, publicacao, usuarioId, usuarioLeitura.apelidos(setOf(usuarioId)))
    }

    fun listar(firebaseUid: String?, publicacaoId: String, pagina: Int, tamanho: Int): PaginaResponse<ComentarioResponse> {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val publicacao = buscarPublicacaoAtiva(publicacaoId)

        val resultado = comentariosRepository.findByPublicacaoIdAndStatus(
            ObjectId(requireNotNull(publicacao.id)),
            StatusComentario.ATIVO,
            PageRequest.of(
                pagina.coerceAtLeast(0),
                tamanho.coerceIn(1, TAMANHO_PAGINA_MAXIMO),
                Sort.by(Sort.Direction.ASC, "dataCriacao"),
            ),
        )
        val apelidos = usuarioLeitura.apelidos(resultado.content.map { it.usuarioId }.toSet())
        return PaginaResponse(
            itens = resultado.content.map { paraResposta(it, publicacao, usuarioId, apelidos) },
            pagina = resultado.number,
            tamanho = resultado.size,
            totalItens = resultado.totalElements,
            totalPaginas = resultado.totalPages,
        )
    }

    fun editar(firebaseUid: String?, comentarioId: String, texto: String?): ComentarioResponse {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val (comentario, publicacao) = buscarComentarioVisivel(comentarioId)

        if (comentario.usuarioId != usuarioId) {
            throw AcessoNegadoException("Somente o autor pode editar este comentário.")
        }
        val textoLimpo = validarTexto(texto)

        val atualizado = comentariosRepository.save(
            comentario.copy(texto = textoLimpo, dataEdicao = Instant.now(clock))
        )
        return paraResposta(atualizado, publicacao, usuarioId, usuarioLeitura.apelidos(setOf(usuarioId)))
    }

    fun remover(firebaseUid: String?, comentarioId: String) {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val (comentario, publicacao) = buscarComentarioVisivel(comentarioId)

        if (!podeRemover(comentario, publicacao, usuarioId)) {
            throw AcessoNegadoException("Somente o autor do comentário ou da publicação pode removê-lo.")
        }
        comentariosRepository.save(comentario.copy(status = StatusComentario.REMOVIDO))
    }

    // ---------------------------------------------------------------- auxiliares

    private fun buscarPublicacaoAtiva(publicacaoId: String): Publicacoes =
        publicacoesRepository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)
            ?: throw PublicacaoNaoEncontradaException()

    /** Comentário ativo cuja publicação também está ativa. Caso contrário, 404. */
    private fun buscarComentarioVisivel(comentarioId: String): Pair<Comentarios, Publicacoes> {
        val comentario = comentariosRepository.findByIdAndStatus(comentarioId, StatusComentario.ATIVO)
            ?: throw ComentarioNaoEncontradoException()
        val publicacao = publicacoesRepository.findByIdAndStatus(
            comentario.publicacaoId.toHexString(), StatusPublicacao.ATIVA
        ) ?: throw ComentarioNaoEncontradoException()
        return comentario to publicacao
    }

    private fun validarTexto(texto: String?): String {
        val limpo = texto?.trim().orEmpty()
        if (limpo.isEmpty()) {
            throw ConteudoInvalidoException("O texto do comentário é obrigatório.")
        }
        if (limpo.length > COMENTARIO_MAX_CARACTERES) {
            throw ConteudoInvalidoException("O comentário deve ter no máximo $COMENTARIO_MAX_CARACTERES caracteres.")
        }
        return limpo
    }

    private fun podeRemover(comentario: Comentarios, publicacao: Publicacoes, usuarioId: ObjectId) =
        comentario.usuarioId == usuarioId || publicacao.usuarioId == usuarioId

    private fun paraResposta(
        comentario: Comentarios,
        publicacao: Publicacoes,
        usuarioId: ObjectId,
        apelidos: Map<ObjectId, String>,
    ) = ComentarioResponse(
        id = requireNotNull(comentario.id),
        publicacaoId = comentario.publicacaoId.toHexString(),
        texto = comentario.texto,
        autor = apelidos[comentario.usuarioId] ?: UsuarioLeitura.AUTOR_PADRAO,
        dataCriacao = comentario.dataCriacao,
        editado = comentario.dataEdicao != null,
        minha = comentario.usuarioId == usuarioId,
        podeRemover = podeRemover(comentario, publicacao, usuarioId),
    )
}
