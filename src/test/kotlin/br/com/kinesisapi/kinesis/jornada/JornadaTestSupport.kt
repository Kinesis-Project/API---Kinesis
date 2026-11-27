package br.com.kinesisapi.kinesis.jornada

import br.com.kinesisapi.kinesis.model.*
import br.com.kinesisapi.kinesis.repository.*
import br.com.kinesisapi.kinesis.service.*
import org.bson.types.ObjectId
import org.mockito.Mockito
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

internal fun jornadaMapper(): JsonMapper = JsonMapper.builder()
    .addModule(KotlinModule.Builder().build()).build()

internal class JornadaMemoria : JornadaRepository by Mockito.mock(JornadaRepository::class.java) {
    val dados = ConcurrentHashMap<String, Jornada>()
    private val trava = Any()

    override fun findByUsuarioId(usuarioId: ObjectId): List<Jornada> =
        dados.values.filter { it.usuarioId == usuarioId }

    override fun findFirstByUsuarioIdOrderByDataInicioDescIdDesc(usuarioId: ObjectId): Jornada? =
        dados.values.filter { it.usuarioId == usuarioId }.maxWithOrNull(
            compareBy<Jornada> { it.dataInicio }.thenBy { it.id })

    override fun findByIdAndUsuarioId(id: String, usuarioId: ObjectId): Jornada? =
        dados[id]?.takeIf { it.usuarioId == usuarioId }

    override fun inserirSeAusente(jornada: Jornada): Boolean = synchronized(trava) {
        if (dados.values.any { it.usuarioId == jornada.usuarioId && it.status == "em_andamento" }) false else {
            val id = jornada.id ?: ObjectId().toHexString()
            dados[id] = jornada.copy(id = id)
            true
        }
    }

    override fun atualizarComControle(id: String, usuarioId: ObjectId, transformar: (Jornada) -> Jornada): Jornada? =
        synchronized(trava) {
            val original = findByIdAndUsuarioId(id, usuarioId) ?: return@synchronized null
            transformar(original).also { dados[id] = it }
        }
}

internal class JornadaFixture {
    val mapper = jornadaMapper()
    val catalogo = JornadaCatalogo(mapper)
    val jornadas = JornadaMemoria()
    val usuarios = Mockito.mock(UsuarioRepository::class.java)
    val usuarioId = ObjectId("000000000000000000000001")
    val outroId = ObjectId("000000000000000000000002")
    val service = JornadaService(jornadas, usuarios, catalogo)

    init {
        Mockito.`when`(usuarios.findByFirebaseUid("uid-a")).thenReturn(usuario(usuarioId, "uid-a"))
        Mockito.`when`(usuarios.findByFirebaseUid("uid-b")).thenReturn(usuario(outroId, "uid-b"))
    }

    fun usuario(id: ObjectId, uid: String) = Usuario(id.toHexString(), "Pessoa fictícia", Date(0),
        "alcool", "Usuario", "Teste", "teste@example.com", "2026-11-25",
        Preferencias(false, "claro"), uid)
}
