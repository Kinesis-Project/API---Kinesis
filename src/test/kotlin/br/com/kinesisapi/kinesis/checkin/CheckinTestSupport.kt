package br.com.kinesisapi.kinesis.checkin

import br.com.kinesisapi.kinesis.controller.*
import br.com.kinesisapi.kinesis.model.*
import br.com.kinesisapi.kinesis.repository.*
import br.com.kinesisapi.kinesis.service.CheckinService
import org.bson.types.ObjectId
import org.mockito.Mockito
import org.springframework.data.domain.*
import org.springframework.http.MediaType
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.util.Date

class CheckinsMemoria : ChekinsRepository by Mockito.mock(ChekinsRepository::class.java) {
    val dados = linkedMapOf<String, Chekins>()
    var consulta: Pair<ObjectId, Pageable>? = null
    override fun <S : Chekins> save(entity: S): S { dados[requireNotNull(entity.id)] = entity; return entity }
    override fun findByIdAndUsuarioId(id: String, usuarioId: ObjectId) = dados[id]?.takeIf { it.usuarioId == usuarioId }
    override fun findByUsuarioId(usuarioId: ObjectId, pageable: Pageable): Slice<Chekins> {
        consulta = usuarioId to pageable
        val ordenados = dados.values.filter { it.usuarioId == usuarioId }
            .sortedWith(compareByDescending<Chekins> { it.dataRegistro }.thenByDescending { it.id })
        val itens = ordenados.drop(pageable.offset.coerceAtMost(ordenados.size.toLong()).toInt()).take(pageable.pageSize)
        return SliceImpl(itens, pageable, pageable.offset + itens.size < ordenados.size)
    }
}

class CheckinFixture {
    val mapper = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()
    val repo = CheckinsMemoria()
    val usuarios = Mockito.mock(UsuarioRepository::class.java)
    val jornadas = Mockito.mock(JornadaRepository::class.java)
    val a = ObjectId("000000000000000000000001")
    val b = ObjectId("000000000000000000000002")
    val service = CheckinService(repo, usuarios, jornadas)
    val mvc = MockMvcBuilders.standaloneSetup(CheckinController(service))
        .setControllerAdvice(CheckinExceptionHandler())
        .setMessageConverters(JacksonJsonHttpMessageConverter(mapper)).build()
    init {
        Mockito.`when`(usuarios.findByFirebaseUid("uid-a")).thenReturn(usuario(a))
        Mockito.`when`(usuarios.findByFirebaseUid("uid-b")).thenReturn(usuario(b))
    }
    fun usuario(id: ObjectId) = Usuario(id.toHexString(), "Pessoa fictícia", Date(0), "ambos", "Usuario",
        "Teste", "teste@example.com", "2026-11-30", Preferencias(false, "claro"))
    fun auth(uid: String) = UsernamePasswordAuthenticationToken(uid, null, emptyList())
    fun post(corpo: String, uid: String = "uid-a") = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/checkins").principal(auth(uid))
        .contentType(MediaType.APPLICATION_JSON).content(corpo)).andReturn().response
    fun get(caminho: String = "", uid: String = "uid-a") = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/checkins$caminho")
        .principal(auth(uid))).andReturn().response
    fun jornada(status: String = "em_andamento", etapas: List<Etapa> = listOf(Etapa("Etapa", "Teste"))) =
        Jornada("000000000000000000000010", "trilha_transformacao", "alcool", "Teste", "Teste", 25,
            status, Date(0), a, etapas, xp = 50)
}
