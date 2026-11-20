package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Chekins
import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface ChekinsRepository : MongoRepository<Chekins, String>{
    fun findByUsuarioId(UsuarioId: ObjectId): List<Chekins>
}
