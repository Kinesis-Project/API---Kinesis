package br.com.kinesisapi.kinesis.repository

import br.com.kinesisapi.kinesis.model.Usuario
import org.springframework.data.mongodb.repository.MongoRepository

interface UsuarioRepository : MongoRepository<Usuario, String>{
    fun findByEmail(email: String): Usuario?
    fun findByFirebaseUid(firebaseUid: String): Usuario?
}