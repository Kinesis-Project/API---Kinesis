package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Jornada
import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface JornadaRepository: MongoRepository<Jornada, String>{
    fun findByUsuarioId(usuarioId: ObjectId): List<Jornada>
}