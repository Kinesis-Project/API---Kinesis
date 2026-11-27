package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Jornada
import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface JornadaRepository : MongoRepository<Jornada, String>, JornadaOperacoes {
    fun findByUsuarioId(usuarioId: ObjectId): List<Jornada>
    fun findFirstByUsuarioIdOrderByDataInicioDescIdDesc(usuarioId: ObjectId): Jornada?
    fun findByIdAndUsuarioId(id: String, usuarioId: ObjectId): Jornada?
}

interface JornadaOperacoes {
    fun inserirSeAusente(jornada: Jornada): Boolean
    fun atualizarComControle(id: String, usuarioId: ObjectId, transformar: (Jornada) -> Jornada): Jornada?
}
