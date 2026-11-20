package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Diario_bordo
import org.bson.types.ObjectId
import org.springframework.data.annotation.Id
import org.springframework.data.mongodb.repository.MongoRepository

interface Diario_bordo_repository: MongoRepository<Diario_bordo, String>{
    fun findByUsuarioId(usuarioId: ObjectId): List<Diario_bordo>
}