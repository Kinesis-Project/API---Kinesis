package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.jornadas
import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface Jornadas_repository: MongoRepository<jornadas, String>{
    fun findByUsuarioId(usuarioId: ObjectId): List<jornadas>
}