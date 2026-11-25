package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Jornada
import org.bson.Document
import org.bson.types.ObjectId
import org.springframework.dao.DuplicateKeyException
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import org.springframework.data.domain.Sort
import org.springframework.data.mongodb.core.index.Index
import org.springframework.data.mongodb.core.index.PartialIndexFilter

class JornadaOperacoesImpl(private val mongo: MongoTemplate) : JornadaOperacoes {
    override fun inserirSeAusente(jornada: Jornada): Boolean {
        // Apenas jornadas ativas disputam a unicidade; as concluídas mantêm seus IDs.
        // O índice é criado na primeira inserção, nunca durante leitura ou inicialização.
        mongo.indexOps("jornadas").createIndex(
            Index().on("usuarioId", Sort.Direction.ASC).unique()
                .partial(PartialIndexFilter.of(Criteria.where("status").`is`("em_andamento")))
                .named("jornada_ativa_por_usuario")
        )
        return try {
            mongo.insert(jornada.copy(id = jornada.id ?: ObjectId().toHexString()))
            true
        } catch (erro: DuplicateKeyException) {
            if (!mongo.exists(Query(Criteria.where("usuarioId").`is`(jornada.usuarioId)
                    .and("status").`is`("em_andamento")), "jornadas")) throw erro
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
