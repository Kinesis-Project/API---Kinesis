package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Jornada
import org.bson.Document
import org.bson.types.ObjectId
import org.springframework.dao.DuplicateKeyException
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import java.security.MessageDigest

class JornadaOperacoesImpl(private val mongo: MongoTemplate) : JornadaOperacoes {
    override fun inserirSeAusente(jornada: Jornada): Boolean {
        // A V1 permite uma única jornada, inclusive após a conclusão. O _id opaco e
        // determinístico utiliza a unicidade nativa do MongoDB, sem novos índices.
        // Documentos antigos mantêm seus IDs e são consultados antes da criação.
        val hash = MessageDigest.getInstance("SHA-256")
            .digest("kinesis:jornada:${jornada.usuarioId.toHexString()}".toByteArray(Charsets.UTF_8))
        val id = hash.take(12).joinToString("") { "%02x".format(it.toInt() and 255) }
        return try {
            mongo.insert(jornada.copy(id = id))
            true
        } catch (erro: DuplicateKeyException) {
            if (!mongo.exists(Query(Criteria.where("_id").`is`(chaveId(id))
                    .and("usuarioId").`is`(jornada.usuarioId)), "jornadas")) throw erro
            false
        }
    }

    private fun chaveId(id: String): Any = if (ObjectId.isValid(id)) ObjectId(id) else id

    override fun atualizarComControle(
        id: String, usuarioId: ObjectId, transformar: (Jornada) -> Jornada
    ): Jornada? {
        val chave = Criteria.where("_id").`is`(chaveId(id)).and("usuarioId").`is`(usuarioId)
        while (true) {
            val original = mongo.findOne(Query(chave), Document::class.java, "jornadas") ?: return null
            val anterior = mongo.converter.read(Jornada::class.java, original)
            val atualizado = transformar(anterior)
            if (atualizado === anterior) return anterior
            val convertido = Document()
            mongo.converter.write(atualizado, convertido)
            val etapasAntigas = (original["etapas"] as? List<*>)?.filterIsInstance<Document>().orEmpty()
            val etapasNovas = (convertido["etapas"] as? List<*>)?.filterIsInstance<Document>().orEmpty()
            val etapasPreservadas = etapasNovas.mapIndexed { indice, etapa ->
                val antiga = etapasAntigas.firstOrNull { it["id"] == etapa["id"] && it["id"] != null }
                    ?: etapasAntigas.getOrNull(indice)
                Document(antiga ?: Document()).apply { putAll(etapa) }
            }
            val filtro = Criteria.where("_id").`is`(chaveId(id)).and("usuarioId").`is`(usuarioId)
                .and("etapas").`is`(original["etapas"])
                .and("xp").`is`(original["xp"])
                .and("status").`is`(original["status"])
                .and("progresso").`is`(original["progresso"])
            val update = Update().set("etapas", etapasPreservadas).set("xp", atualizado.xp)
                .set("status", atualizado.status).set("progresso", atualizado.progresso)
                .set("versaoTrilha", atualizado.versaoTrilha)
            if (mongo.updateFirst(Query(filtro), update, "jornadas").matchedCount == 1L) return atualizado
            // Outra requisição venceu: reler e aplicar as regras sobre o estado atual.
        }
    }
}
