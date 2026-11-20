package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.model.Usuario
import br.com.kinesisapi.kinesis.repository.UsuarioRepository
import org.springframework.stereotype.Service

@Service
class usuarioService(
    private val usuarioRepository: UsuarioRepository
){

    fun criarSaudacao(apelido: String): String {
        return "Olá, $apelido! Bem-vindo ao Kinesis!"
    }
    fun buscarPorId(id: String): Usuario?{
        return usuarioRepository.findById(id).orElse(null)
    }
}