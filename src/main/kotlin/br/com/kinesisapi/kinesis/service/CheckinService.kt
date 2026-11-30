package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.dto.checkin.*
import br.com.kinesisapi.kinesis.model.Chekins
import br.com.kinesisapi.kinesis.repository.*
import org.bson.types.ObjectId
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import java.time.format.DateTimeFormatterBuilder
import java.util.Date

class CheckinErro(val status: Int, val codigo: String, mensagem: String) : RuntimeException(mensagem) {
    companion object {
        fun dadosInvalidos() = CheckinErro(400, "DADOS_INVALIDOS", "Dados inválidos.")
    }
}

@Service
class CheckinService(private val repository: ChekinsRepository,
    private val usuarios: UsuarioRepository, private val jornadas: JornadaRepository) {

    private fun dono(uid: String?): ObjectId {
        if (uid.isNullOrBlank()) throw CheckinErro(401, "NAO_AUTENTICADO", "Autenticação necessária.")
        val id = usuarios.findByFirebaseUid(uid)?.id
        if (id == null || !ObjectId.isValid(id)) throw CheckinErro(404, "PERFIL_NAO_ENCONTRADO",
            "Conclua seu cadastro para iniciar ou acessar seus check-ins.")
        return ObjectId(id)
    }

    fun criar(uid: String?, entrada: CheckinEntrada): CheckinRegistro {
        val usuarioId = dono(uid)
        val jornada = jornadas.findFirstByUsuarioIdOrderByDataInicioDescIdDesc(usuarioId)
        val encerrada = jornada == null || jornada.status.equals("concluida", true) ||
            (jornada.etapas.isNotEmpty() && jornada.etapas.all { it.status })
        val registro = Chekins(ObjectId().toHexString(), usuarioId, entrada.intensidade,
            entrada.observacao, Date(), if (encerrada) null else jornada.id)
        return resposta(repository.save(registro))
    }

    fun listar(uid: String?, page: Int, size: Int): CheckinPagina {
        val usuarioId = dono(uid)
        if (page < 0 || size !in 1..100) throw CheckinErro.dadosInvalidos()
        val ordenacao = Sort.by(Sort.Direction.DESC, "dataRegistro", "id")
        val pagina = repository.findByUsuarioId(usuarioId, PageRequest.of(page, size, ordenacao))
        return CheckinPagina(pagina.content.map(::resposta), page, size, pagina.hasNext())
    }

    fun consultar(uid: String?, id: String): CheckinRegistro {
        val usuarioId = dono(uid)
        if (!id.matches(Regex("[0-9a-fA-F]{24}"))) throw CheckinErro.dadosInvalidos()
        val registro = repository.findByIdAndUsuarioId(id.lowercase(), usuarioId)
            ?: throw CheckinErro(404, "CHECKIN_NAO_ENCONTRADO", "Check-in não encontrado.")
        return resposta(registro)
    }

    private fun resposta(registro: Chekins) = CheckinRegistro(requireNotNull(registro.id), registro.intensidade,
        registro.observacao, DateTimeFormatterBuilder().appendInstant(3).toFormatter()
            .format(registro.dataRegistro.toInstant()), registro.jornadaId)
}
