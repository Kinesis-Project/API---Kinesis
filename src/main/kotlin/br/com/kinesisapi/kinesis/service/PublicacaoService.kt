package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.dto.PaginaResponse
import br.com.kinesisapi.kinesis.dto.PublicacaoResponse
import br.com.kinesisapi.kinesis.dto.TEXTO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ConteudoInvalidoException
import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.model.Publicacoes
import br.com.kinesisapi.kinesis.model.StatusPublicacao
import br.com.kinesisapi.kinesis.repository.Publicacoes_repository
import org.bson.Document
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
    private val clock: Clock = Clock.systemUTC(),
) {

    companion object {
        const val TAMANHO_PAGINA_MAXIMO = 50
        private const val COLECAO_USUARIOS = "usuarios"
        private const val AUTOR_PADRAO = "Usuário Kinesis"
    }

    fun criar(usuarioIdHeader: String?, texto: String?): PublicacaoResponse {
        val usuarioId = identificarUsuario(usuarioIdHeader)
        val textoLimpo = validarTexto(texto)

        val publicacao = publicacoesRepository.save(
            Publicacoes(
                texto = textoLimpo,
                dataCriacao = Instant.now(clock),
                status = StatusPublicacao.ATIVA,
                usuarioId = usuarioId,
            )
        )
        return paraResposta(publicacao, usuarioId, buscarApelidos(setOf(usuarioId)))
    }

    fun listarFeed(usuarioIdHeader: String?, pagina: Int, tamanho: Int): PaginaResponse<PublicacaoResponse> {
        val usuarioId = identificarUsuario(usuarioIdHeader)
        val resultado = publicacoesRepository.findByStatus(StatusPublicacao.ATIVA, paginacao(pagina, tamanho))
        return paraPagina(resultado, usuarioId)
    }

    fun listarMinhas(usuarioIdHeader: String?, pagina: Int, tamanho: Int): PaginaResponse<PublicacaoResponse> {
        val usuarioId = identificarUsuario(usuarioIdHeader)
        val resultado = publicacoesRepository.findByUsuarioIdAndStatus(
            usuarioId, StatusPublicacao.ATIVA, paginacao(pagina, tamanho)
        )
        return paraPagina(resultado, usuarioId)
    }

    fun buscarPorId(usuarioIdHeader: String?, id: String): PublicacaoResponse {
        val usuarioId = identificarUsuario(usuarioIdHeader)
        val publicacao = buscarAtiva(id)
        return paraResposta(publicacao, usuarioId, buscarApelidos(setOf(publicacao.usuarioId)))
    }

    /** Registra o apoio do usuário. É idempotente: apoiar de novo não soma outro apoio. */
    fun apoiar(usuarioIdHeader: String?, id: String): PublicacaoResponse {
        val usuarioId = identificarUsuario(usuarioIdHeader)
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
        return paraResposta(atualizada, usuarioId, buscarApelidos(setOf(atualizada.usuarioId)))
    }

    /** Exclusão lógica: a publicação some do app, mas o registro fica no banco. Só o autor pode remover. */
    fun remover(usuarioIdHeader: String?, id: String) {
        val usuarioId = identificarUsuario(usuarioIdHeader)
        val publicacao = buscarAtiva(id)

        if (publicacao.usuarioId != usuarioId) {
            throw AcessoNegadoException("Somente o autor pode remover esta publicação.")
        }
        publicacoesRepository.save(publicacao.copy(status = StatusPublicacao.REMOVIDA))
    }

    // ---------------------------------------------------------------- auxiliares

    /**
     * Converte o ID recebido no header e confirma que o usuário existe.
     * TEMPORÁRIO: quando houver autenticação (JWT), o ID deve vir do token, não de um header.
     */
    private fun identificarUsuario(usuarioIdHeader: String?): ObjectId {
        val valor = usuarioIdHeader?.trim()
        if (valor.isNullOrEmpty() || !ObjectId.isValid(valor)) throw NaoAutenticadoException()

        val usuarioId = ObjectId(valor)
        val existe = mongoTemplate.exists(Query(Criteria.where("_id").`is`(usuarioId)), COLECAO_USUARIOS)
        if (!existe) throw NaoAutenticadoException()
        return usuarioId
    }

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

    /**
     * Busca apenas o campo "apelido" dos autores. Nenhum outro dado pessoal
     * (nome, e-mail, nascimento, temaJornada) é lido do banco.
     */
    private fun buscarApelidos(ids: Set<ObjectId>): Map<ObjectId, String> {
        if (ids.isEmpty()) return emptyMap()
        val consulta = Query(Criteria.where("_id").`in`(ids))
        consulta.fields().include("apelido")
        return mongoTemplate.find(consulta, Document::class.java, COLECAO_USUARIOS)
            .mapNotNull { doc ->
                val id = doc.getObjectId("_id") ?: return@mapNotNull null
                val apelido = doc.getString("apelido")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                id to apelido
            }
            .toMap()
    }

    private fun paraPagina(resultado: Page<Publicacoes>, usuarioId: ObjectId): PaginaResponse<PublicacaoResponse> {
        val apelidos = buscarApelidos(resultado.content.map { it.usuarioId }.toSet())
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
        autor = apelidos[publicacao.usuarioId] ?: AUTOR_PADRAO,
        apoios = publicacao.apoios,
        dataCriacao = publicacao.dataCriacao,
        minha = publicacao.usuarioId == usuarioId,
        apoiadaPorMim = usuarioId in publicacao.apoiadores,
    )
}
