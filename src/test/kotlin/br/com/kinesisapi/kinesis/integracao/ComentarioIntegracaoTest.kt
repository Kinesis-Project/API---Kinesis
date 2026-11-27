package br.com.kinesisapi.kinesis.integracao

import br.com.kinesisapi.kinesis.security.FirebaseTokenService
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import org.bson.Document
import org.bson.types.ObjectId
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import tools.jackson.databind.json.JsonMapper
import java.util.Date
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Integração completa de comentários: Spring + Spring Security + MongoDB reais,
 * com os validadores de produção de "publicacoes" e "comentarios".
 * Mesmas regras de PublicacaoIntegracaoTest: só roda com KINESIS_IT_MONGODB_URI em banco "*_test".
 */
@SpringBootTest(properties = ["firebase.project-id=kinesis-test"])
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KINESIS_IT_MONGODB_URI", matches = ".+")
class ComentarioIntegracaoTest {

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun mongo(registro: DynamicPropertyRegistry) {
            val uri = System.getenv("KINESIS_IT_MONGODB_URI")
            val banco = uri.substringAfterLast('/').substringBefore('?')
            require(banco.endsWith("_test")) {
                "Recusado: o teste de integração apaga dados e só roda em banco terminado em _test (recebido: '$banco')."
            }
            registro.add("spring.mongodb.uri") { uri }
        }

        // Validador existente em produção na collection "comentarios" (conferido no Atlas).
        val VALIDADOR_COMENTARIOS: Document = Document.parse(
            """
            { "${'$'}jsonSchema": {
                "title": "Kinesis.comentarios", "bsonType": "object",
                "required": ["usuarioId", "publicacaoId", "texto", "dataCriacao", "status"],
                "properties": {
                  "usuarioId": { "bsonType": "objectId" },
                  "publicacaoId": { "bsonType": "objectId" },
                  "texto": { "bsonType": "string" },
                  "dataCriacao": { "bsonType": "date" },
                  "status": { "bsonType": "string", "enum": ["ativo", "oculto", "removido"] }
                } } }
            """
        )
    }

    @MockitoBean lateinit var firebaseApp: FirebaseApp
    @MockitoBean lateinit var firebaseAuth: FirebaseAuth
    @MockitoBean lateinit var tokenService: FirebaseTokenService

    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var mongo: MongoTemplate

    private val json = JsonMapper.builder().build()

    // Clara é autora da publicação; Ana comenta; Bruno é um terceiro.
    private val idClara = ObjectId("6b00ccf082815026dfc07e0c")
    private val idAna = ObjectId("6b00ccf082815026dfc07e0a")
    private val idBruno = ObjectId("6b00ccf082815026dfc07e0b")

    @BeforeEach
    fun preparar() {
        listOf("publicacoes", "comentarios", "usuarios").forEach { mongo.dropCollection(it) }
        mongo.db.runCommand(Document("create", "publicacoes").append("validator", PublicacaoIntegracaoTest.VALIDADOR_PUBLICACOES)
            .append("validationLevel", "strict").append("validationAction", "error"))
        mongo.db.runCommand(Document("create", "comentarios").append("validator", VALIDADOR_COMENTARIOS)
            .append("validationLevel", "strict").append("validationAction", "error"))

        mongo.getCollection("usuarios").insertMany(listOf(
            usuario(idClara, "uid-clara", "Clara"),
            usuario(idAna, "uid-ana", "Ana"),
            usuario(idBruno, "uid-bruno", "Bruno"),
        ))
        mapOf("token-clara" to "uid-clara", "token-ana" to "uid-ana", "token-bruno" to "uid-bruno",
            "token-sem-perfil" to "uid-sem-perfil").forEach { (t, uid) ->
            Mockito.`when`(tokenService.verificarEObterUid(t)).thenReturn(uid)
        }
    }

    private fun usuario(id: ObjectId, uid: String, apelido: String) = Document("_id", id)
        .append("nome", "Nome privado de $apelido").append("nascimento", Date(0))
        .append("temaJornada", "alcool").append("tipoPerfil", "jornada_pessoal")
        .append("apelido", apelido).append("email", "${apelido.lowercase()}@example.com")
        .append("dataCadastro", "2026-11-25")
        .append("preferencias", Document("notificacoes", true).append("tema", "claro"))
        .append("firebaseUid", uid)

    private fun MockHttpServletRequestBuilder.token(t: String) = header("Authorization", "Bearer $t")

    private fun MockHttpServletRequestBuilder.texto(t: String) =
        contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(mapOf("texto" to t)))

    private fun executar(req: MockHttpServletRequestBuilder): MockHttpServletResponse = mvc.perform(req).andReturn().response

    private fun idDe(resposta: MockHttpServletResponse) = json.readTree(resposta.contentAsString)["id"].asString()

    private fun comentarioNoBanco(id: String): Document =
        assertNotNull(mongo.getCollection("comentarios").find(Document("_id", ObjectId(id))).first())

    private fun criarPublicacaoDaClara(): String {
        val criada = executar(post("/api/publicacoes").token("token-clara").texto("Hoje foi difícil, mas segui."))
        assertEquals(201, criada.status)
        return idDe(criada)
    }

    @Test
    fun `fluxo completo de comentarios com regras de autorizacao`() {
        val publicacao = criarPublicacaoDaClara()

        // Sem token / conta sem perfil
        assertEquals(401, executar(get("/api/publicacoes/$publicacao/comentarios")).status)
        assertEquals(404, executar(post("/api/publicacoes/$publicacao/comentarios").token("token-sem-perfil").texto("Oi")).status)

        // Ana comenta -> 201, autora real é Ana
        val criado = executar(post("/api/publicacoes/$publicacao/comentarios").token("token-ana").texto("  Força, Clara!  "))
        assertEquals(201, criado.status)
        val comentario = idDe(criado)
        assertEquals(idAna, comentarioNoBanco(comentario).getObjectId("usuarioId"))
        assertTrue(comentarioNoBanco(comentario)["dataCriacao"] is Date)

        // Bruno (terceiro) tenta editar e remover, inclusive forjando X-Usuario-Id -> 403
        assertEquals(403, executar(put("/api/comentarios/$comentario").token("token-bruno").texto("hack")).status)
        assertEquals(403, executar(put("/api/comentarios/$comentario").token("token-bruno")
            .header("X-Usuario-Id", idAna.toHexString()).texto("hack")).status)
        assertEquals(403, executar(delete("/api/comentarios/$comentario").token("token-bruno")).status)
        // A autora da publicação também não edita comentário alheio
        assertEquals(403, executar(put("/api/comentarios/$comentario").token("token-clara").texto("hack")).status)
        assertEquals("Força, Clara!", comentarioNoBanco(comentario).getString("texto"))

        // Ana edita o próprio -> 200 e a edição fica registrada
        val editado = executar(put("/api/comentarios/$comentario").token("token-ana").texto("Força, Clara! Estamos juntas."))
        assertEquals(200, editado.status)
        assertTrue(json.readTree(editado.contentAsString)["editado"].asBoolean())
        assertNotNull(comentarioNoBanco(comentario).getDate("dataEdicao"))

        // Listagem vista por Bruno: só o apelido, sem dados pessoais
        val lista = executar(get("/api/publicacoes/$publicacao/comentarios").token("token-bruno"))
        assertEquals(200, lista.status)
        assertEquals("Ana", json.readTree(lista.contentAsString)["itens"][0]["autor"].asString())
        listOf("ana@example.com", "Nome privado", "uid-ana", idAna.toHexString()).forEach {
            assertFalse(lista.contentAsString.contains(it), "listagem expôs '$it'")
        }

        // Clara (autora da publicação) remove o comentário de Ana -> 204, exclusão lógica
        assertEquals(204, executar(delete("/api/comentarios/$comentario").token("token-clara")).status)
        assertEquals("removido", comentarioNoBanco(comentario).getString("status"))
        assertEquals(404, executar(put("/api/comentarios/$comentario").token("token-ana").texto("x")).status)
    }

    @Test
    fun `publicacao removida deixa seus comentarios indisponiveis`() {
        val publicacao = criarPublicacaoDaClara()
        val comentario = idDe(executar(post("/api/publicacoes/$publicacao/comentarios").token("token-ana").texto("Oi")))

        assertEquals(204, executar(delete("/api/publicacoes/$publicacao").token("token-clara")).status)

        assertEquals(404, executar(get("/api/publicacoes/$publicacao/comentarios").token("token-ana")).status)
        assertEquals(404, executar(post("/api/publicacoes/$publicacao/comentarios").token("token-ana").texto("Oi")).status)
        assertEquals(404, executar(put("/api/comentarios/$comentario").token("token-ana").texto("x")).status)
        assertEquals(404, executar(delete("/api/comentarios/$comentario").token("token-ana")).status)
        // O documento continua no banco (nada é apagado fisicamente).
        assertEquals("ativo", comentarioNoBanco(comentario).getString("status"))
    }

    @Test
    fun `entradas invalidas retornam erros controlados`() {
        val publicacao = criarPublicacaoDaClara()
        assertEquals(400, executar(post("/api/publicacoes/$publicacao/comentarios").token("token-ana").texto("   ")).status)
        assertEquals(400, executar(post("/api/publicacoes/$publicacao/comentarios").token("token-ana").texto("a".repeat(501))).status)
        assertEquals(404, executar(post("/api/publicacoes/nao-e-objectid/comentarios").token("token-ana").texto("Oi")).status)
        assertEquals(404, executar(put("/api/comentarios/nao-e-objectid").token("token-ana").texto("Oi")).status)
        assertEquals(404, executar(delete("/api/comentarios/nao-e-objectid").token("token-ana")).status)
        assertEquals(0L, mongo.getCollection("comentarios").countDocuments())
    }

    @Test
    fun `comentario legado no formato de producao continua legivel`() {
        val publicacao = criarPublicacaoDaClara()
        // Formato do documento existente no Atlas (sem dataEdicao e sem _class).
        mongo.getCollection("comentarios").insertOne(Document("_id", ObjectId("6aec80846fc8ea786e7c1bad"))
            .append("publicacaoId", ObjectId(publicacao)).append("usuarioId", idClara)
            .append("texto", "Que bom ver você dando esses passos!").append("dataCriacao", Date(0))
            .append("status", "ativo"))

        val lista = executar(get("/api/publicacoes/$publicacao/comentarios").token("token-ana"))
        assertEquals(200, lista.status)
        val item = json.readTree(lista.contentAsString)["itens"][0]
        assertEquals("Clara", item["autor"].asString())
        assertFalse(item["editado"].asBoolean())
    }
}
