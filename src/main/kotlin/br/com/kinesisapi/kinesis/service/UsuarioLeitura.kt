package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import org.bson.Document
import org.bson.types.ObjectId
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.stereotype.Component

/**
 * Leituras mínimas da collection "usuarios", compartilhadas entre os services
 * da comunidade. Só consulta a existência do usuário e o apelido. Nenhum outro
 * dado pessoal (nome, e-mail, nascimento, temaJornada) é lido.
 */
@Component
class UsuarioLeitura(
    private val mongoTemplate: MongoTemplate,
) {

    companion object {
        private const val COLECAO_USUARIOS = "usuarios"
        const val AUTOR_PADRAO = "Usuário Kinesis"
    }

    /**
     * Converte o ID recebido no header e confirma que o usuário existe.
     * TEMPORÁRIO: quando houver autenticação (JWT), o ID deve vir do token, não de um header.
     */
    fun identificar(usuarioIdHeader: String?): ObjectId {
        val valor = usuarioIdHeader?.trim()
        if (valor.isNullOrEmpty() || !ObjectId.isValid(valor)) throw NaoAutenticadoException()

        val usuarioId = ObjectId(valor)
        val existe = mongoTemplate.exists(Query(Criteria.where("_id").`is`(usuarioId)), COLECAO_USUARIOS)
        if (!existe) throw NaoAutenticadoException()
        return usuarioId
    }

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
