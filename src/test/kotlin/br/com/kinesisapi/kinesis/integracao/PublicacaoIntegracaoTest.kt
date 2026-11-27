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
import kotlin.test.assertTrue

/**
 * Integração completa: aplicação Spring real + Spring Security real + MongoDB real.
 * Só a verificação do token no Google (FirebaseTokenService) é simulada.
 *
 * Roda apenas com KINESIS_IT_MONGODB_URI definida e EXIGE um banco cujo nome termina
 * em "_test": as collections usadas são apagadas a cada teste. Nunca aponte para o banco real.
 *   ex.: KINESIS_IT_MONGODB_URI=mongodb://localhost:27017/kinesis_test
 */
@SpringBootTest(properties = ["firebase.project-id=kinesis-test"])
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KINESIS_IT_MONGODB_URI", matches = ".+")
class PublicacaoIntegracaoTest {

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

        // Cópia do validador aplicado em produção (ver descrição do PR #1).
        val VALIDADOR_PUBLICACOES: Document = Document.parse(
            """
            { "${'$'}jsonSchema": {
                "title": "Kinesis.publicacoes", "bsonType": "object",
                "required": ["usuarioId", "texto", "dataCriacao", "apoios", "status"],
                "properties": {
                  "usuarioId": { "bsonType": "objectId" },
                  "texto": { "bsonType": "string" },
                  "dataCriacao": { "bsonType": "date" },
                  "apoios": { "bsonType": "int", "minimum": 0 },
                  "status": { "bsonType": "string", "enum": ["ativa", "oculta", "removida"] },
                  "apoiadores": { "bsonType": "array", "items": { "bsonType": "objectId" } }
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

    private val idA = ObjectId("6b00ccf082815026dfc07e0a")
    private val idB = ObjectId("6b00ccf082815026dfc07e0b")

    @BeforeEach
    fun preparar() {
        listOf("publicacoes", "comentarios", "usuarios").forEach { mongo.dropCollection(it) }
        mongo.db.runCommand(Document("create", "publicacoes").append("validator", VALIDADOR_PUBLICACOES)
            .append("validationLevel", "strict").append("validationAction", "error"))

        mongo.getCollection("usuarios").insertMany(listOf(
            usuario(idA, "uid-a", "Ana", "ana@example.com"),
            usuario(idB, "uid-b", "Bruno", "bruno@example.com"),
        ))
        mapOf("token-a" to "uid-a", "token-b" to "uid-b", "token-sem-perfil" to "uid-sem-perfil").forEach { (t, uid) ->
            Mockito.`when`(tokenService.verificarEObterUid(t)).thenReturn(uid)
        }
        Mockito.`when`(tokenService.verificarEObterUid("token-invalido"))
            .thenThrow(IllegalArgumentException("token inválido"))
    }

    private fun usuario(id: ObjectId, uid: String, apelido: String, email: String) = Document("_id", id)
        .append("nome", "Nome privado de $apelido").append("nascimento", Date(0))
        .append("temaJornada", "alcool").append("tipoPerfil", "jornada_pessoal")
        .append("apelido", apelido).append("email", email).append("dataCadastro", "2026-11-25")
        .append("preferencias", Document("notificacoes", true).append("tema", "claro"))
        .append("firebaseUid", uid)

    private fun MockHttpServletRequestBuilder.token(t: String) = header("Authorization", "Bearer $t")

    private fun criar(token: String, texto: String) = mvc.perform(
        post("/api/publicacoes").token(token).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(mapOf("texto" to texto)))
    ).andReturn().response

    private fun publicacaoNoBanco(id: String): Document =
        mongo.getCollection("publicacoes").find(Document("_id", ObjectId(id))).first()!!

    @Test
    fun `fluxo completo de publicacoes com dois usuarios autenticados`() {
        // Sem token / token inválido / conta sem perfil
        assertEquals(401, mvc.perform(get("/api/publicacoes")).andReturn().response.status)
        assertEquals(401, mvc.perform(get("/api/publicacoes").token("token-invalido")).andReturn().response.status)
        val semPerfil = mvc.perform(get("/api/publicacoes").token("token-sem-perfil")).andReturn().response
        assertEquals(404, semPerfil.status)
        assertTrue(semPerfil.contentAsString.contains("PERFIL_NAO_ENCONTRADO"))

        // A cria (tentando forjar o autor no corpo) -> 201, autor real é A
        val criada = criar("token-a", "  Primeira semana firme!  ")
        assertEquals(201, criada.status)
        val id = json.readTree(criada.contentAsString)["id"].asString()
        val doc = publicacaoNoBanco(id)
        assertEquals(idA, doc.getObjectId("usuarioId"))
        assertEquals("Primeira semana firme!", doc.getString("texto"))
        assertTrue(doc["dataCriacao"] is Date, "dataCriacao deve ser salva como date (validador)")

        // B consulta o feed -> 200, vê apenas o apelido de A
        val feed = mvc.perform(get("/api/publicacoes").token("token-b")).andReturn().response
        assertEquals(200, feed.status)
        val item = json.readTree(feed.contentAsString)["itens"][0]
        assertEquals("Ana", item["autor"].asString())
        assertFalse(item["minha"].asBoolean())
        listOf("ana@example.com", "Nome privado", "uid-a", idA.toHexString()).forEach {
            assertFalse(feed.contentAsString.contains(it), "feed expôs '$it'")
        }

        // B tenta remover a publicação de A (inclusive forjando X-Usuario-Id) -> 403
        assertEquals(403, mvc.perform(delete("/api/publicacoes/$id").token("token-b")).andReturn().response.status)
        assertEquals(403, mvc.perform(delete("/api/publicacoes/$id").token("token-b")
            .header("X-Usuario-Id", idA.toHexString())).andReturn().response.status)
        assertEquals("ativa", publicacaoNoBanco(id).getString("status"))

        // Apoio idempotente e atômico
        repeat(2) {
            assertEquals(200, mvc.perform(post("/api/publicacoes/$id/apoios").token("token-a")).andReturn().response.status)
        }
        assertEquals(1, publicacaoNoBanco(id).getInteger("apoios"))
        mvc.perform(post("/api/publicacoes/$id/apoios").token("token-b"))
        assertEquals(2, publicacaoNoBanco(id).getInteger("apoios"))

        // Minhas: A vê a sua; B não vê nada
        assertTrue(mvc.perform(get("/api/publicacoes/minhas").token("token-a")).andReturn().response.contentAsString.contains(id))
        assertFalse(mvc.perform(get("/api/publicacoes/minhas").token("token-b")).andReturn().response.contentAsString.contains(id))

        // A remove -> 204, exclusão lógica
        assertEquals(204, mvc.perform(delete("/api/publicacoes/$id").token("token-a")).andReturn().response.status)
        assertEquals("removida", publicacaoNoBanco(id).getString("status"))
        assertEquals(404, mvc.perform(get("/api/publicacoes/$id").token("token-a")).andReturn().response.status)
    }

    @Test
    fun `autor edita a propria publicacao e outro usuario nao`() {
        val id = json.readTree(criar("token-a", "Texto original").contentAsString)["id"].asString()

        // B tenta editar (inclusive forjando X-Usuario-Id) -> 403, nada muda
        assertEquals(403, mvc.perform(put("/api/publicacoes/$id").token("token-b").header("X-Usuario-Id", idA.toHexString())
            .contentType(MediaType.APPLICATION_JSON).content("{\"texto\":\"hack\"}")).andReturn().response.status)
        assertEquals("Texto original", publicacaoNoBanco(id).getString("texto"))

        // A edita, tentando também mudar o status para "oculta" -> 200; status não muda
        val editada = mvc.perform(put("/api/publicacoes/$id").token("token-a").contentType(MediaType.APPLICATION_JSON)
            .content("{\"texto\":\"  Texto revisado  \",\"status\":\"oculta\"}")).andReturn().response
        assertEquals(200, editada.status)
        assertTrue(json.readTree(editada.contentAsString)["editado"].asBoolean())
        val doc = publicacaoNoBanco(id)
        assertEquals("Texto revisado", doc.getString("texto"))
        assertEquals("ativa", doc.getString("status"))
        assertTrue(doc["dataEdicao"] is Date)

        // Texto inválido na edição -> 400
        assertEquals(400, mvc.perform(put("/api/publicacoes/$id").token("token-a").contentType(MediaType.APPLICATION_JSON)
            .content("{\"texto\":\"   \"}")).andReturn().response.status)
    }

    @Test
    fun `retirar apoio e idempotente e o contador nunca fica negativo`() {
        val id = json.readTree(criar("token-a", "Preciso de forças").contentAsString)["id"].asString()

        // Retirar sem ter apoiado: nada muda
        assertEquals(200, mvc.perform(delete("/api/publicacoes/$id/apoios").token("token-b")).andReturn().response.status)
        assertEquals(0, publicacaoNoBanco(id).getInteger("apoios"))

        mvc.perform(post("/api/publicacoes/$id/apoios").token("token-a"))
        mvc.perform(post("/api/publicacoes/$id/apoios").token("token-b"))
        assertEquals(2, publicacaoNoBanco(id).getInteger("apoios"))

        // B retira duas vezes: conta só uma; o apoio de A continua
        repeat(2) {
            assertEquals(200, mvc.perform(delete("/api/publicacoes/$id/apoios").token("token-b")).andReturn().response.status)
        }
        val doc = publicacaoNoBanco(id)
        assertEquals(1, doc.getInteger("apoios"))
        assertEquals(listOf(idA), doc.getList("apoiadores", ObjectId::class.java))

        // B pode apoiar de novo depois de retirar
        mvc.perform(post("/api/publicacoes/$id/apoios").token("token-b"))
        assertEquals(2, publicacaoNoBanco(id).getInteger("apoios"))
    }

    @Test
    fun `entradas invalidas retornam erros controlados`() {
        assertEquals(400, criar("token-a", "   ").status)
        assertEquals(400, criar("token-a", "a".repeat(1001)).status)
        assertEquals(400, mvc.perform(post("/api/publicacoes").token("token-a")
            .contentType(MediaType.APPLICATION_JSON).content("{\"texto\":")).andReturn().response.status)
        assertEquals(404, mvc.perform(get("/api/publicacoes/nao-e-objectid").token("token-a")).andReturn().response.status)
        assertEquals(404, mvc.perform(post("/api/publicacoes/nao-e-objectid/apoios").token("token-a")).andReturn().response.status)
        assertEquals(400, mvc.perform(get("/api/publicacoes").param("tamanho", "x").token("token-a")).andReturn().response.status)
        assertEquals(0L, mongo.getCollection("publicacoes").countDocuments())
    }

    @Test
    fun `publicacao legada ja migrada continua legivel`() {
        // Formato do documento existente em produção após a migração (sem apoiadores e sem _class).
        mongo.getCollection("publicacoes").insertOne(Document("_id", ObjectId("6aec7fdb6fc8ea786e7c1ba7"))
            .append("usuarioId", idA).append("texto", "Cada pequeno passo importa.")
            .append("dataCriacao", Date(0)).append("apoios", 0).append("status", "ativa"))

        val resposta = mvc.perform(get("/api/publicacoes/6aec7fdb6fc8ea786e7c1ba7").token("token-b")).andReturn().response
        assertEquals(200, resposta.status)
        assertEquals("Ana", json.readTree(resposta.contentAsString)["autor"].asString())
    }

    @Test
    fun `rotas de jornadas continuam protegidas e acessiveis com token`() {
        assertEquals(401, mvc.perform(get("/api/jornadas/atual")).andReturn().response.status)
        // Com token válido a rota é alcançada (404 = usuário ainda sem jornada), e não bloqueada (403).
        assertEquals(404, mvc.perform(get("/api/jornadas/atual").token("token-a")).andReturn().response.status)
    }
}
