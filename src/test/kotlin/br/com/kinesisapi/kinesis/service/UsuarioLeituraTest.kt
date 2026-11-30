package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PerfilNaoEncontradoException
import br.com.kinesisapi.kinesis.model.Preferencias
import br.com.kinesisapi.kinesis.model.Usuario
import br.com.kinesisapi.kinesis.repository.UsuarioRepository
import org.bson.Document
import org.bson.types.ObjectId
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Query
import java.util.Date
import kotlin.test.assertEquals

class UsuarioLeituraTest {

    private val usuarios = mock(UsuarioRepository::class.java)
    private val mongoTemplate = mock(MongoTemplate::class.java)
    private val leitura = UsuarioLeitura(usuarios, mongoTemplate)

    private val idMongo = ObjectId("6aec7b8f6fc8ea786e7c1b97")

    @Test
    fun `resolve o ID MongoDB a partir do Firebase UID`() {
        `when`(usuarios.findByFirebaseUid("uid-a")).thenReturn(usuario(idMongo.toHexString(), "uid-a"))
        assertEquals(idMongo, leitura.identificar("uid-a"))
    }

    @Test
    fun `sem UID autenticado lanca nao autenticado sem consultar o banco`() {
        assertThrows<NaoAutenticadoException> { leitura.identificar(null) }
        assertThrows<NaoAutenticadoException> { leitura.identificar("  ") }
        verifyNoInteractions(usuarios)
    }

    @Test
    fun `conta Firebase sem perfil ou com ID invalido lanca perfil nao encontrado`() {
        `when`(usuarios.findByFirebaseUid("uid-sem-perfil")).thenReturn(null)
        `when`(usuarios.findByFirebaseUid("uid-id-legado")).thenReturn(usuario("id-nao-objectid", "uid-id-legado"))

        assertThrows<PerfilNaoEncontradoException> { leitura.identificar("uid-sem-perfil") }
        assertThrows<PerfilNaoEncontradoException> { leitura.identificar("uid-id-legado") }
    }

    @Test
    fun `apelidos le somente o campo apelido`() {
        `when`(mongoTemplate.find(qualquer(Query::class.java), igual(Document::class.java), igual("usuarios")))
            .thenReturn(listOf(Document("_id", idMongo).append("apelido", "Ana")))

        val resultado = leitura.apelidos(setOf(idMongo))

        val captor = ArgumentCaptor.forClass(Query::class.java)
        verify(mongoTemplate).find(captor.capture(), igual(Document::class.java), igual("usuarios"))
        assertEquals(Document("apelido", 1), captor.value.fieldsObject)
        assertEquals(mapOf(idMongo to "Ana"), resultado)
    }

    private fun usuario(id: String, uid: String) = Usuario(
        id = id, nome = "Pessoa fictícia", nascimento = Date(0), temaJornada = "alcool",
        tipoPerfil = "jornada_pessoal", apelido = "Ana", email = "ficticio@example.com",
        dataCadastro = "2026-11-25", preferencias = Preferencias(false, "claro"), firebaseUid = uid,
    )

    private fun <T> igual(valor: T): T {
        ArgumentMatchers.eq(valor)
        return valor
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> qualquer(tipo: Class<T>): T {
        ArgumentMatchers.any(tipo)
        return null as T
    }
}
