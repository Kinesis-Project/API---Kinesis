package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Publicacoes
import org.bson.types.ObjectId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.mongodb.repository.MongoRepository

interface Publicacoes_repository: MongoRepository<Publicacoes, String>{
    fun findByUsuarioId(UsuarioId: ObjectId ): List<Publicacoes>

    fun findByStatus(status: String, pageable: Pageable): Page<Publicacoes>

    fun findByUsuarioIdAndStatus(usuarioId: ObjectId, status: String, pageable: Pageable): Page<Publicacoes>

    fun findByIdAndStatus(id: String, status: String): Publicacoes?
}
