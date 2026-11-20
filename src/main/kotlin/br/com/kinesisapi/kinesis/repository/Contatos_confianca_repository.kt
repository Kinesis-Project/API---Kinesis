package br.com.kinesisapi.kinesis.repository


import br.com.kinesisapi.kinesis.model.Contatos_confianca
import br.com.kinesisapi.kinesis.model.jornadas
import org.bson.types.ObjectId
import org.springframework.data.mongodb.repository.MongoRepository

interface Contatos_confianca_repository: MongoRepository<Contatos_confianca,String>{
    fun findByUsuarioId(usuarioId: ObjectId): List<Contatos_confianca>

}
