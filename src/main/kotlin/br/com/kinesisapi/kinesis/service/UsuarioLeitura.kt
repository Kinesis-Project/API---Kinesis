package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PerfilNaoEncontradoException
import br.com.kinesisapi.kinesis.repository.UsuarioRepository
import org.bson.Document
import org.bson.types.ObjectId
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.stereotype.Component

/**
 * Leituras de usuário compartilhadas pelos módulos da comunidade (publicações e comentários).
 *
 * Identidade: o único dado aceito é o Firebase UID que o Spring Security extraiu de um
 * token já verificado (FirebaseAuthenticationFilter). Nenhum ID enviado pelo cliente,
 * em header ou corpo, é usado como prova de identidade.
 */
@Component
class UsuarioLeitura(
    private val usuarioRepository: UsuarioRepository,
    private val mongoTemplate: MongoTemplate,
) {

    companion object {
        private const val COLECAO_USUARIOS = "usuarios"
        const val AUTOR_PADRAO = "Usuário Kinesis"
    }

    /**
     * Converte o Firebase UID autenticado no ID MongoDB do perfil.
     * - UID ausente: 401 (só acontece se a rota não estiver protegida pelo Spring Security);
     * - conta Firebase válida, mas sem perfil cadastrado: 404 PERFIL_NAO_ENCONTRADO,
     *   no mesmo padrão do módulo de Jornadas.
     */
    fun identificar(firebaseUid: String?): ObjectId {
        if (firebaseUid.isNullOrBlank()) throw NaoAutenticadoException()
        val id = usuarioRepository.findByFirebaseUid(firebaseUid)?.id
        if (id == null || !ObjectId.isValid(id)) throw PerfilNaoEncontradoException()
        return ObjectId(id)
    }

    /**
     * Busca apenas o campo "apelido" dos autores. Nome, e-mail, nascimento,
     * temaJornada e firebaseUid nunca são lidos aqui.
     */
    fun apelidos(ids: Set<ObjectId>): Map<ObjectId, String> {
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
}
