package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Comentarios
import org.bson.types.ObjectId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.mongodb.repository.MongoRepository

interface Comentarios_repository: MongoRepository<Comentarios, String>{
    fun findByPublicacaoId(publicacaoId: ObjectId): List<Comentarios>

    fun findByPublicacaoIdAndStatus(publicacaoId: ObjectId, status: String, pageable: Pageable): Page<Comentarios>

    fun findByIdAndStatus(id: String, status: String): Comentarios?
}
