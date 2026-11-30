package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.dto.TEXTO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ConteudoInvalidoException
import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PerfilNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.model.Publicacoes
import br.com.kinesisapi.kinesis.model.StatusPublicacao
import br.com.kinesisapi.kinesis.model.Preferencias
import br.com.kinesisapi.kinesis.model.Usuario
import br.com.kinesisapi.kinesis.repository.Publicacoes_repository
import br.com.kinesisapi.kinesis.repository.UsuarioRepository
import org.bson.Document
import org.bson.types.ObjectId
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Date
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PublicacaoServiceTest {

    private companion object {
        const val UID_AUTOR = "firebase-uid-autor"
        const val UID_OUTRO = "firebase-uid-outro"
    }

    private val agora = Instant.parse("2026-11-24T12:00:00Z")
    private val autorId = ObjectId("6aec7b8f6fc8ea786e7c1b97")
    private val outroUsuarioId = ObjectId("6b00ccf082815026dfc07e63")
    private val publicacaoId = "6aec7fdb6fc8ea786e7c1ba7"

    private lateinit var repository: Publicacoes_repository
    private lateinit var mongoTemplate: MongoTemplate
    private lateinit var usuarioRepository: UsuarioRepository
    private lateinit var service: PublicacaoService

    @BeforeEach
    fun setUp() {
        repository = mock(Publicacoes_repository::class.java)
        mongoTemplate = mock(MongoTemplate::class.java)
        usuarioRepository = mock(UsuarioRepository::class.java)
        // UsuarioLeitura real: o teste cobre também a resolução Firebase UID -> ID MongoDB.
        val usuarioLeitura = UsuarioLeitura(usuarioRepository, mongoTemplate)
        service = PublicacaoService(repository, mongoTemplate, usuarioLeitura, Clock.fixed(agora, ZoneOffset.UTC))

        // Dois usuários autenticados pelo Firebase, ambos com perfil MongoDB.
        `when`(usuarioRepository.findByFirebaseUid(UID_AUTOR)).thenReturn(usuario(autorId, UID_AUTOR))
        `when`(usuarioRepository.findByFirebaseUid(UID_OUTRO)).thenReturn(usuario(outroUsuarioId, UID_OUTRO))
        `when`(mongoTemplate.find(qualquer(Query::class.java), igual(Document::class.java), igual("usuarios")))
            .thenReturn(listOf(Document("_id", autorId).append("apelido", "Esperanca27")))
        `when`(repository.save(qualquer(Publicacoes::class.java))).thenAnswer { invocacao ->
            val p = invocacao.getArgument<Publicacoes>(0)
            if (p.id == null) p.copy(id = publicacaoId) else p
        }
    }

    // ------------------------------------------------------------------ criar

    @Test
    fun `criar salva publicacao ativa com autor do header, texto sem espacos e data do servidor`() {
        val resposta = service.criar(UID_AUTOR, "   Hoje foi um bom dia.  ")

        val captor = ArgumentCaptor.forClass(Publicacoes::class.java)
        verify(repository).save(captor.capture())
        val salva = captor.value
        assertEquals("Hoje foi um bom dia.", salva.texto)
        assertEquals(autorId, salva.usuarioId)
        assertEquals(StatusPublicacao.ATIVA, salva.status)
        assertEquals(0, salva.apoios)
        assertEquals(agora, salva.dataCriacao)

        assertEquals(publicacaoId, resposta.id)
        assertEquals("Esperanca27", resposta.autor)
        assertTrue(resposta.minha)
    }

    @Test
    fun `criar rejeita texto vazio ou so com espacos`() {
        assertThrows<ConteudoInvalidoException> { service.criar(UID_AUTOR, "    ") }
        assertThrows<ConteudoInvalidoException> { service.criar(UID_AUTOR, null) }
        verify(repository, never()).save(qualquer(Publicacoes::class.java))
    }

    @Test
    fun `criar rejeita texto acima do limite`() {
        val longo = "a".repeat(TEXTO_MAX_CARACTERES + 1)
        assertThrows<ConteudoInvalidoException> { service.criar(UID_AUTOR, longo) }
        verify(repository, never()).save(qualquer(Publicacoes::class.java))
    }

    @Test
    fun `criar aceita texto exatamente no limite`() {
        service.criar(UID_AUTOR, "a".repeat(TEXTO_MAX_CARACTERES))
        verify(repository).save(qualquer(Publicacoes::class.java))
    }

    @Test
    fun `sem identidade autenticada retorna nao autenticado`() {
        assertThrows<NaoAutenticadoException> { service.criar(null, "texto") }
        assertThrows<NaoAutenticadoException> { service.criar("   ", "texto") }
        verify(repository, never()).save(qualquer(Publicacoes::class.java))
    }

    @Test
    fun `conta Firebase sem perfil MongoDB nao pode publicar`() {
        `when`(usuarioRepository.findByFirebaseUid("uid-sem-perfil")).thenReturn(null)

        assertThrows<PerfilNaoEncontradoException> { service.criar("uid-sem-perfil", "texto") }
        assertThrows<PerfilNaoEncontradoException> { service.listarFeed("uid-sem-perfil", 0, 20) }
        verify(repository, never()).save(qualquer(Publicacoes::class.java))
    }

    @Test
    fun `ID MongoDB passado como se fosse UID nao e aceito como identidade`() {
        // O service só aceita o Firebase UID verificado; um ID MongoDB de outra pessoa não resolve perfil.
        `when`(usuarioRepository.findByFirebaseUid(autorId.toHexString())).thenReturn(null)

        assertThrows<PerfilNaoEncontradoException> { service.criar(autorId.toHexString(), "texto") }
    }

    // ---------------------------------------------------------------- remover

    @Test
    fun `autor consegue remover - exclusao logica`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(publicacaoDoAutor())

        service.remover(UID_AUTOR, publicacaoId)

        val captor = ArgumentCaptor.forClass(Publicacoes::class.java)
        verify(repository).save(captor.capture())
        assertEquals(StatusPublicacao.REMOVIDA, captor.value.status)
        verify(repository, never()).deleteById(ArgumentMatchers.anyString())
    }

    @Test
    fun `outro usuario nao pode remover publicacao alheia`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(publicacaoDoAutor())

        assertThrows<AcessoNegadoException> { service.remover(UID_OUTRO, publicacaoId) }
        verify(repository, never()).save(qualquer(Publicacoes::class.java))
    }

    @Test
    fun `remover publicacao inexistente ou ja removida retorna nao encontrada`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(null)
        assertThrows<PublicacaoNaoEncontradaException> { service.remover(UID_AUTOR, publicacaoId) }
    }

    // ----------------------------------------------------------------- apoiar

    @Test
    fun `apoiar usa update atomico que impede apoio duplicado`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA))
            .thenReturn(publicacaoDoAutor())
            .thenReturn(publicacaoDoAutor().copy(apoios = 1, apoiadores = setOf(outroUsuarioId)))

        val resposta = service.apoiar(UID_OUTRO, publicacaoId)

        val queryCaptor = ArgumentCaptor.forClass(Query::class.java)
        val updateCaptor = ArgumentCaptor.forClass(Update::class.java)
        verify(mongoTemplate).updateFirst(queryCaptor.capture(), updateCaptor.capture(), igual(Publicacoes::class.java))
        assertEquals(Document("\$ne", outroUsuarioId), queryCaptor.value.queryObject["apoiadores"])
        assertEquals(Document("apoios", 1), updateCaptor.value.updateObject["\$inc"])

        assertEquals(1, resposta.apoios)
        assertTrue(resposta.apoiadaPorMim)
        assertFalse(resposta.minha)
    }

    // ----------------------------------------------------------------- editar

    @Test
    fun `autor edita a propria publicacao e a edicao fica registrada`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(publicacaoDoAutor())

        val resposta = service.editar(UID_AUTOR, publicacaoId, "  Texto revisado.  ")

        val captor = ArgumentCaptor.forClass(Publicacoes::class.java)
        verify(repository).save(captor.capture())
        assertEquals("Texto revisado.", captor.value.texto)
        assertEquals(agora, captor.value.dataEdicao)
        assertEquals(StatusPublicacao.ATIVA, captor.value.status)
        assertEquals(publicacaoDoAutor().dataCriacao, captor.value.dataCriacao)
        assertTrue(resposta.editado)
    }

    @Test
    fun `outro usuario nao pode editar publicacao alheia`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(publicacaoDoAutor())

        assertThrows<AcessoNegadoException> { service.editar(UID_OUTRO, publicacaoId, "hack") }
        verify(repository, never()).save(qualquer(Publicacoes::class.java))
    }

    @Test
    fun `editar com texto invalido ou publicacao inexistente retorna erro`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(publicacaoDoAutor())
        assertThrows<ConteudoInvalidoException> { service.editar(UID_AUTOR, publicacaoId, "   ") }
        assertThrows<ConteudoInvalidoException> {
            service.editar(UID_AUTOR, publicacaoId, "a".repeat(TEXTO_MAX_CARACTERES + 1))
        }

        `when`(repository.findByIdAndStatus("removida", StatusPublicacao.ATIVA)).thenReturn(null)
        assertThrows<PublicacaoNaoEncontradaException> { service.editar(UID_AUTOR, "removida", "Oi") }
        verify(repository, never()).save(qualquer(Publicacoes::class.java))
    }

    // ---------------------------------------------------------- retirar apoio

    @Test
    fun `retirar apoio usa update atomico que so age se o usuario tiver apoiado`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA))
            .thenReturn(publicacaoDoAutor().copy(apoios = 1, apoiadores = setOf(outroUsuarioId)))
            .thenReturn(publicacaoDoAutor())

        val resposta = service.retirarApoio(UID_OUTRO, publicacaoId)

        val queryCaptor = ArgumentCaptor.forClass(Query::class.java)
        val updateCaptor = ArgumentCaptor.forClass(Update::class.java)
        verify(mongoTemplate).updateFirst(queryCaptor.capture(), updateCaptor.capture(), igual(Publicacoes::class.java))
        // Filtro exige que o usuário esteja em "apoiadores": sem apoio prévio, nada muda (nunca fica negativo).
        assertEquals(outroUsuarioId, queryCaptor.value.queryObject["apoiadores"])
        assertEquals(Document("apoios", -1), updateCaptor.value.updateObject["\$inc"])
        assertEquals(Document("apoiadores", outroUsuarioId), updateCaptor.value.updateObject["\$pull"])

        assertEquals(0, resposta.apoios)
        assertFalse(resposta.apoiadaPorMim)
    }

    @Test
    fun `retirar apoio de publicacao inexistente retorna 404`() {
        `when`(repository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(null)
        assertThrows<PublicacaoNaoEncontradaException> { service.retirarApoio(UID_OUTRO, publicacaoId) }
    }

    // ----------------------------------------------------- privacidade / feed

    @Test
    fun `feed le somente o apelido do autor e nao expoe usuarioId`() {
        `when`(repository.findByStatus(igual(StatusPublicacao.ATIVA), qualquer(Pageable::class.java)))
            .thenReturn(PageImpl(listOf(publicacaoDoAutor())))

        val pagina = service.listarFeed(UID_OUTRO, 0, 20)

        val consultaCaptor = ArgumentCaptor.forClass(Query::class.java)
        verify(mongoTemplate).find(consultaCaptor.capture(), igual(Document::class.java), igual("usuarios"))
        assertEquals(Document("apelido", 1), consultaCaptor.value.fieldsObject)

        val item = pagina.itens.single()
        assertEquals("Esperanca27", item.autor)
        assertFalse(item.minha)
        assertFalse(item.toString().contains(autorId.toHexString()))
    }

    @Test
    fun `tamanho de pagina e limitado`() {
        var paginacaoUsada: Pageable? = null
        `when`(repository.findByStatus(igual(StatusPublicacao.ATIVA), qualquer(Pageable::class.java)))
            .thenAnswer { invocacao ->
                paginacaoUsada = invocacao.getArgument(1)
                PageImpl(emptyList<Publicacoes>())
            }

        service.listarFeed(UID_AUTOR, -5, 10_000)

        assertEquals(0, paginacaoUsada?.pageNumber)
        assertEquals(PublicacaoService.TAMANHO_PAGINA_MAXIMO, paginacaoUsada?.pageSize)
    }

    // -------------------------------------------------------------- auxiliares

    private fun publicacaoDoAutor() = Publicacoes(
        id = publicacaoId,
        texto = "Cada pequeno passo importa.",
        dataCriacao = Instant.parse("2026-11-05T00:00:00Z"),
        status = StatusPublicacao.ATIVA,
        usuarioId = autorId,
    )

    private fun usuario(id: ObjectId, uid: String) = Usuario(
        id = id.toHexString(), nome = "Pessoa fictícia", nascimento = Date(0), temaJornada = "alcool",
        tipoPerfil = "jornada_pessoal", apelido = "Apelido", email = "ficticio@example.com",
        dataCadastro = "2026-11-25", preferencias = Preferencias(false, "claro"), firebaseUid = uid,
    )

    /** `ArgumentMatchers.eq` retorna null, o que quebra parâmetros não-nulos em Kotlin. */
    private fun <T> igual(valor: T): T {
        ArgumentMatchers.eq(valor)
        return valor
    }

    /** `ArgumentMatchers.any` retorna null, o que quebra parâmetros não-nulos em Kotlin. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> qualquer(tipo: Class<T>): T {
        ArgumentMatchers.any(tipo)
        return null as T
    }
}
