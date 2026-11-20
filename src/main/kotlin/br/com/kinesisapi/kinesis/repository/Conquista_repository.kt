package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Conquista
import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository


interface Conquista_repository: MongoRepository<Conquista, String>{
    fun findByUsuarioId(usuarioId: ObjectId): List<Conquista>
}