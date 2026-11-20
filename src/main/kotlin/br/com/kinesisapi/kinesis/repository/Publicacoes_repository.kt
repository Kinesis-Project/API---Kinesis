package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Publicacoes
import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface Publicacoes_repository: MongoRepository<Publicacoes, String>{
    fun findByUsuarioId(UsuarioId: ObjectId ): List<Publicacoes>
}