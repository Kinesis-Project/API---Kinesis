package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.dto.PaginaResponse
import br.com.kinesisapi.kinesis.dto.PublicacaoResponse
import br.com.kinesisapi.kinesis.dto.TEXTO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ConteudoInvalidoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.model.Publicacoes
import br.com.kinesisapi.kinesis.model.StatusPublicacao
import br.com.kinesisapi.kinesis.repository.Publicacoes_repository
import org.bson.types.ObjectId
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant

@Service
class PublicacaoService(
    private val publicacoesRepository: Publicacoes_repository,
    private val mongoTemplate: MongoTemplate,
    private val usuarioLeitura: UsuarioLeitura,
    private val clock: Clock = Clock.systemUTC(),
) {

    companion object {
        const val TAMANHO_PAGINA_MAXIMO = 50
    }

    fun criar(firebaseUid: String?, texto: String?): PublicacaoResponse {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val textoLimpo = validarTexto(texto)

        val publicacao = publicacoesRepository.save(
            Publicacoes(
                texto = textoLimpo,
                dataCriacao = Instant.now(clock),
                status = StatusPublicacao.ATIVA,
                usuarioId = usuarioId,
            )
        )
        return paraResposta(publicacao, usuarioId, usuarioLeitura.apelidos(setOf(usuarioId)))
    }

    fun listarFeed(firebaseUid: String?, pagina: Int, tamanho: Int): PaginaResponse<PublicacaoResponse> {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val resultado = publicacoesRepository.findByStatus(StatusPublicacao.ATIVA, paginacao(pagina, tamanho))
        return paraPagina(resultado, usuarioId)
    }

    fun listarMinhas(firebaseUid: String?, pagina: Int, tamanho: Int): PaginaResponse<PublicacaoResponse> {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val resultado = publicacoesRepository.findByUsuarioIdAndStatus(
            usuarioId, StatusPublicacao.ATIVA, paginacao(pagina, tamanho)
        )
        return paraPagina(resultado, usuarioId)
    }

    fun buscarPorId(firebaseUid: String?, id: String): PublicacaoResponse {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val publicacao = buscarAtiva(id)
        return paraResposta(publicacao, usuarioId, usuarioLeitura.apelidos(setOf(publicacao.usuarioId)))
    }

    /** Registra o apoio do usuário. É idempotente: apoiar de novo não soma outro apoio. */
    fun apoiar(firebaseUid: String?, id: String): PublicacaoResponse {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        buscarAtiva(id)

        // Operação atômica no MongoDB: só incrementa se o usuário ainda não estiver em "apoiadores".
        val filtro = Query(
            Criteria.where("id").`is`(id)
                .and("status").`is`(StatusPublicacao.ATIVA)
                .and("apoiadores").ne(usuarioId)
        )
        val alteracao = Update().addToSet("apoiadores", usuarioId).inc("apoios", 1)
        mongoTemplate.updateFirst(filtro, alteracao, Publicacoes::class.java)

        val atualizada = buscarAtiva(id)
        return paraResposta(atualizada, usuarioId, usuarioLeitura.apelidos(setOf(atualizada.usuarioId)))
    }

    /** Só o autor edita. Registra a data da edição; status e apoios não mudam. */
    fun editar(firebaseUid: String?, id: String, texto: String?): PublicacaoResponse {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val publicacao = buscarAtiva(id)

        if (publicacao.usuarioId != usuarioId) {
            throw AcessoNegadoException("Somente o autor pode editar esta publicação.")
        }
        val textoLimpo = validarTexto(texto)

        val atualizada = publicacoesRepository.save(
            publicacao.copy(texto = textoLimpo, dataEdicao = Instant.now(clock))
        )
        return paraResposta(atualizada, usuarioId, usuarioLeitura.apelidos(setOf(atualizada.usuarioId)))
    }

    /**
     * Retira o apoio do usuário. Idempotente: se ele não tinha apoiado, nada muda.
     * Operação atômica: só decrementa se o usuário estiver em "apoiadores", então o contador nunca fica negativo.
     */
    fun retirarApoio(firebaseUid: String?, id: String): PublicacaoResponse {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        buscarAtiva(id)

        val filtro = Query(
            Criteria.where("id").`is`(id)
                .and("status").`is`(StatusPublicacao.ATIVA)
                .and("apoiadores").`is`(usuarioId)
        )
        val alteracao = Update().pull("apoiadores", usuarioId).inc("apoios", -1)
        mongoTemplate.updateFirst(filtro, alteracao, Publicacoes::class.java)

        val atualizada = buscarAtiva(id)
        return paraResposta(atualizada, usuarioId, usuarioLeitura.apelidos(setOf(atualizada.usuarioId)))
    }

    /** Exclusão lógica: a publicação some do app, mas o registro fica no banco. Só o autor pode remover. */
    fun remover(firebaseUid: String?, id: String) {
        val usuarioId = usuarioLeitura.identificar(firebaseUid)
        val publicacao = buscarAtiva(id)

        if (publicacao.usuarioId != usuarioId) {
            throw AcessoNegadoException("Somente o autor pode remover esta publicação.")
        }
        publicacoesRepository.save(publicacao.copy(status = StatusPublicacao.REMOVIDA))
    }

    // ---------------------------------------------------------------- auxiliares

    private fun validarTexto(texto: String?): String {
        val limpo = texto?.trim().orEmpty()
        if (limpo.isEmpty()) {
            throw ConteudoInvalidoException("O texto da publicação é obrigatório.")
        }
        if (limpo.length > TEXTO_MAX_CARACTERES) {
            throw ConteudoInvalidoException("O texto deve ter no máximo $TEXTO_MAX_CARACTERES caracteres.")
        }
        return limpo
    }

    private fun buscarAtiva(id: String): Publicacoes =
        publicacoesRepository.findByIdAndStatus(id, StatusPublicacao.ATIVA)
            ?: throw PublicacaoNaoEncontradaException()

    private fun paginacao(pagina: Int, tamanho: Int) = PageRequest.of(
        pagina.coerceAtLeast(0),
        tamanho.coerceIn(1, TAMANHO_PAGINA_MAXIMO),
        Sort.by(Sort.Direction.DESC, "dataCriacao"),
    )

    private fun paraPagina(resultado: Page<Publicacoes>, usuarioId: ObjectId): PaginaResponse<PublicacaoResponse> {
        val apelidos = usuarioLeitura.apelidos(resultado.content.map { it.usuarioId }.toSet())
        return PaginaResponse(
            itens = resultado.content.map { paraResposta(it, usuarioId, apelidos) },
            pagina = resultado.number,
            tamanho = resultado.size,
            totalItens = resultado.totalElements,
            totalPaginas = resultado.totalPages,
        )
    }

    private fun paraResposta(
        publicacao: Publicacoes,
        usuarioId: ObjectId,
        apelidos: Map<ObjectId, String>,
    ) = PublicacaoResponse(
        id = requireNotNull(publicacao.id),
        texto = publicacao.texto,
        autor = apelidos[publicacao.usuarioId] ?: UsuarioLeitura.AUTOR_PADRAO,
        apoios = publicacao.apoios,
        dataCriacao = publicacao.dataCriacao,
        editado = publicacao.dataEdicao != null,
        minha = publicacao.usuarioId == usuarioId,
        apoiadaPorMim = usuarioId in publicacao.apoiadores,
    )
}
