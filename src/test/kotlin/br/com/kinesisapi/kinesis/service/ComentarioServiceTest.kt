package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.dto.COMENTARIO_MAX_CARACTERES
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ComentarioNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.ConteudoInvalidoException
import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PerfilNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import br.com.kinesisapi.kinesis.model.Comentarios
import br.com.kinesisapi.kinesis.model.Publicacoes
import br.com.kinesisapi.kinesis.model.StatusComentario
import br.com.kinesisapi.kinesis.model.StatusPublicacao
import br.com.kinesisapi.kinesis.repository.Comentarios_repository
import br.com.kinesisapi.kinesis.repository.Publicacoes_repository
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
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ComentarioServiceTest {

    private companion object {
        const val UID_AUTORA = "firebase-uid-autora"
        const val UID_ANA = "firebase-uid-ana"
        const val UID_BRUNO = "firebase-uid-bruno"
        const val UID_SEM_PERFIL = "firebase-uid-sem-perfil"
    }

    private val agora = Instant.parse("2026-11-25T12:00:00Z")

    // Esperanca27 é autora da publicação; Ana comenta; Bruno é um terceiro.
    private val autoraPublicacao = ObjectId("6aec7b8f6fc8ea786e7c1b97")
    private val ana = ObjectId("6b00ccf082815026dfc07e63")
    private val bruno = ObjectId("6b00ccf082815026dfc07e99")

    private val publicacaoId = "6aec7fdb6fc8ea786e7c1ba7"
    private val comentarioId = "6aec80846fc8ea786e7c1bad"

    private lateinit var comentariosRepository: Comentarios_repository
    private lateinit var publicacoesRepository: Publicacoes_repository
    private lateinit var usuarioLeitura: UsuarioLeitura
    private lateinit var service: ComentarioService

    @BeforeEach
    fun setUp() {
        comentariosRepository = mock(Comentarios_repository::class.java)
        publicacoesRepository = mock(Publicacoes_repository::class.java)
        usuarioLeitura = mock(UsuarioLeitura::class.java)
        service = ComentarioService(
            comentariosRepository, publicacoesRepository, usuarioLeitura, Clock.fixed(agora, ZoneOffset.UTC)
        )

        // Identidade: Firebase UID (vindo do token) -> ID MongoDB do perfil.
        `when`(usuarioLeitura.identificar(UID_AUTORA)).thenReturn(autoraPublicacao)
        `when`(usuarioLeitura.identificar(UID_ANA)).thenReturn(ana)
        `when`(usuarioLeitura.identificar(UID_BRUNO)).thenReturn(bruno)
        `when`(usuarioLeitura.identificar(null)).thenThrow(NaoAutenticadoException())
        `when`(usuarioLeitura.identificar(UID_SEM_PERFIL)).thenThrow(PerfilNaoEncontradoException())
        `when`(usuarioLeitura.apelidos(qualquerValor()))
            .thenReturn(mapOf(ana to "Ana", autoraPublicacao to "Esperanca27"))

        `when`(publicacoesRepository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(publicacao())
        `when`(comentariosRepository.findByIdAndStatus(comentarioId, StatusComentario.ATIVO)).thenReturn(comentarioDaAna())
        `when`(comentariosRepository.save(qualquer(Comentarios::class.java))).thenAnswer { invocacao ->
            val c = invocacao.getArgument<Comentarios>(0)
            if (c.id == null) c.copy(id = comentarioId) else c
        }
    }

    // ------------------------------------------------------------------ criar

    @Test
    fun `criar comentario em publicacao ativa`() {
        val resposta = service.criar(UID_ANA, publicacaoId, "  Força! Você consegue.  ")

        val captor = ArgumentCaptor.forClass(Comentarios::class.java)
        verify(comentariosRepository).save(captor.capture())
        val salvo = captor.value
        assertEquals("Força! Você consegue.", salvo.texto)
        assertEquals(ana, salvo.usuarioId)
        assertEquals(ObjectId(publicacaoId), salvo.publicacaoId)
        assertEquals(StatusComentario.ATIVO, salvo.status)
        assertEquals(agora, salvo.dataCriacao)

        assertEquals("Ana", resposta.autor)
        assertTrue(resposta.minha)
        assertTrue(resposta.podeRemover)
        assertFalse(resposta.editado)
    }

    @Test
    fun `criar comentario em publicacao inexistente ou removida retorna 404`() {
        `when`(publicacoesRepository.findByIdAndStatus("6aec7fdb6fc8ea786e7c1000", StatusPublicacao.ATIVA)).thenReturn(null)

        assertThrows<PublicacaoNaoEncontradaException> {
            service.criar(UID_ANA, "6aec7fdb6fc8ea786e7c1000", "Oi")
        }
        verify(comentariosRepository, never()).save(qualquer(Comentarios::class.java))
    }

    @Test
    fun `criar rejeita texto vazio e acima de 500 caracteres`() {
        assertThrows<ConteudoInvalidoException> { service.criar(UID_ANA, publicacaoId, "   ") }
        assertThrows<ConteudoInvalidoException> {
            service.criar(UID_ANA, publicacaoId, "a".repeat(COMENTARIO_MAX_CARACTERES + 1))
        }
        verify(comentariosRepository, never()).save(qualquer(Comentarios::class.java))
    }

    @Test
    fun `criar sem usuario identificado retorna nao autenticado`() {
        assertThrows<NaoAutenticadoException> { service.criar(null, publicacaoId, "Oi") }
    }

    @Test
    fun `conta Firebase sem perfil MongoDB nao pode comentar`() {
        assertThrows<PerfilNaoEncontradoException> { service.criar(UID_SEM_PERFIL, publicacaoId, "Oi") }
        verify(comentariosRepository, never()).save(qualquer(Comentarios::class.java))
    }

    // ----------------------------------------------------------------- listar

    @Test
    fun `listar comentarios de publicacao ativa em ordem cronologica`() {
        var paginacao: Pageable? = null
        `when`(comentariosRepository.findByPublicacaoIdAndStatus(
            igual(ObjectId(publicacaoId)), igual(StatusComentario.ATIVO), qualquer(Pageable::class.java)
        )).thenAnswer { invocacao ->
            paginacao = invocacao.getArgument(2)
            PageImpl(listOf(comentarioDaAna()))
        }

        val pagina = service.listar(UID_AUTORA, publicacaoId, 0, 999)

        assertEquals(ComentarioService.TAMANHO_PAGINA_MAXIMO, paginacao?.pageSize)
        assertNotNull(paginacao?.sort?.getOrderFor("dataCriacao")?.isAscending)
        val item = pagina.itens.single()
        assertEquals("Ana", item.autor)
        assertFalse(item.minha)          // a autora da publicação não escreveu o comentário...
        assertTrue(item.podeRemover)     // ...mas pode removê-lo
    }

    @Test
    fun `listar comentarios de publicacao removida retorna 404`() {
        `when`(publicacoesRepository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(null)
        assertThrows<PublicacaoNaoEncontradaException> { service.listar(UID_ANA, publicacaoId, 0, 20) }
    }

    // ----------------------------------------------------------------- editar

    @Test
    fun `autor edita o proprio comentario`() {
        val resposta = service.editar(UID_ANA, comentarioId, "Texto corrigido")

        val captor = ArgumentCaptor.forClass(Comentarios::class.java)
        verify(comentariosRepository).save(captor.capture())
        assertEquals("Texto corrigido", captor.value.texto)
        assertEquals(agora, captor.value.dataEdicao)
        assertTrue(resposta.editado)
    }

    @Test
    fun `nem a autora da publicacao nem terceiros podem editar comentario alheio`() {
        assertThrows<AcessoNegadoException> { service.editar(UID_AUTORA, comentarioId, "x") }
        assertThrows<AcessoNegadoException> { service.editar(UID_BRUNO, comentarioId, "x") }
        verify(comentariosRepository, never()).save(qualquer(Comentarios::class.java))
    }

    @Test
    fun `editar com texto invalido retorna erro de conteudo`() {
        assertThrows<ConteudoInvalidoException> { service.editar(UID_ANA, comentarioId, "  ") }
    }

    @Test
    fun `editar comentario inexistente retorna 404`() {
        `when`(comentariosRepository.findByIdAndStatus("naoexiste", StatusComentario.ATIVO)).thenReturn(null)
        assertThrows<ComentarioNaoEncontradoException> { service.editar(UID_ANA, "naoexiste", "x") }
    }

    @Test
    fun `comentario de publicacao removida nao pode ser editado`() {
        `when`(publicacoesRepository.findByIdAndStatus(publicacaoId, StatusPublicacao.ATIVA)).thenReturn(null)
        assertThrows<ComentarioNaoEncontradoException> { service.editar(UID_ANA, comentarioId, "x") }
    }

    // ---------------------------------------------------------------- remover

    @Test
    fun `autor do comentario remove - exclusao logica`() {
        service.remover(UID_ANA, comentarioId)

        val captor = ArgumentCaptor.forClass(Comentarios::class.java)
        verify(comentariosRepository).save(captor.capture())
        assertEquals(StatusComentario.REMOVIDO, captor.value.status)
        verify(comentariosRepository, never()).deleteById(ArgumentMatchers.anyString())
    }

    @Test
    fun `autora da publicacao pode remover comentario na sua publicacao`() {
        service.remover(UID_AUTORA, comentarioId)
        verify(comentariosRepository).save(qualquer(Comentarios::class.java))
    }

    @Test
    fun `terceiro nao pode remover comentario`() {
        assertThrows<AcessoNegadoException> { service.remover(UID_BRUNO, comentarioId) }
        verify(comentariosRepository, never()).save(qualquer(Comentarios::class.java))
    }

    // -------------------------------------------------------------- auxiliares

    private fun publicacao() = Publicacoes(
        id = publicacaoId,
        texto = "Cada pequeno passo importa.",
        dataCriacao = Instant.parse("2026-11-05T00:00:00Z"),
        status = StatusPublicacao.ATIVA,
        usuarioId = autoraPublicacao,
    )

    private fun comentarioDaAna() = Comentarios(
        id = comentarioId,
        publicacaoId = ObjectId(publicacaoId),
        usuarioId = ana,
        texto = "Que bom ver você dando esses passos!",
        dataCriacao = Instant.parse("2026-11-05T00:00:00Z"),
        status = StatusComentario.ATIVO,
    )

    /** `ArgumentMatchers.eq` retorna null, o que quebra parâmetros não-nulos em Kotlin. */
    private fun <T> igual(valor: T): T {
        ArgumentMatchers.eq(valor)
        return valor
    }

    /** Versão de `qualquer` para tipos genéricos, como Set<ObjectId>. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> qualquerValor(): T {
        ArgumentMatchers.any<T>()
        return null as T
    }

    /** `ArgumentMatchers.any` retorna null, o que quebra parâmetros não-nulos em Kotlin. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> qualquer(tipo: Class<T>): T {
        ArgumentMatchers.any(tipo)
        return null as T
    }
}
