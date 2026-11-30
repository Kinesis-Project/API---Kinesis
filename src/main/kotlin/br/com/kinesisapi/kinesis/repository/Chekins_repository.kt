package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Chekins
import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Slice

interface ChekinsRepository : MongoRepository<Chekins, String>{
    fun findByUsuarioId(UsuarioId: ObjectId): List<Chekins>
    fun findByUsuarioId(usuarioId: ObjectId, pageable: Pageable): Slice<Chekins>
    fun findByIdAndUsuarioId(id: String, usuarioId: ObjectId): Chekins?
}
