package br.com.kinesisapi.kinesis.checkin

import br.com.kinesisapi.kinesis.model.Chekins
import br.com.kinesisapi.kinesis.repository.ChekinsRepository
import org.bson.Document
import org.bson.types.ObjectId
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.mongodb.core.MongoOperations
import org.springframework.data.mongodb.core.convert.*
import org.springframework.data.mongodb.core.mapping.MongoMappingContext
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory
import kotlin.test.*

class CheckinRepositoryTest {
    private val conversoes = MongoCustomConversions.create { }
    private val contexto = MongoMappingContext().also {
        it.setSimpleTypeHolder(conversoes.simpleTypeHolder)
        it.setInitialEntitySet(setOf(Chekins::class.java)); it.afterPropertiesSet()
    }
    private val converter = MappingMongoConverter(NoOpDbRefResolver.INSTANCE, contexto).also {
        it.setCustomConversions(conversoes); it.afterPropertiesSet()
    }
    private val mongo = Mockito.mock(MongoOperations::class.java, Mockito.RETURNS_DEEP_STUBS).also {
        Mockito.`when`(it.converter).thenReturn(converter)
        Mockito.`when`(it.getCollectionName(Chekins::class.java)).thenReturn("checkins")
    }
    private fun repository() = MongoRepositoryFactory(mongo).getRepository(ChekinsRepository::class.java)
    @Test fun springDataAplicaDonoOrdenacaoOffsetELimiteNoMongoSemCarregarHistoricoCompleto() {
        val dono = ObjectId("000000000000000000000001")
        Mockito.`when`(mongo.query(Chekins::class.java).`as`(Chekins::class.java)
            .matching(Mockito.any(Query::class.java)).all()).thenReturn(emptyList())
        Mockito.clearInvocations(mongo.query(Chekins::class.java).`as`(Chekins::class.java))
        val repo = repository()
        val pagina = repo.findByUsuarioId(dono, PageRequest.of(2, 20, Sort.by(Sort.Direction.DESC, "dataRegistro", "id")))
        assertTrue(pagina.isEmpty)
        val captor = ArgumentCaptor.forClass(Query::class.java)
        Mockito.verify(mongo.query(Chekins::class.java).`as`(Chekins::class.java)).matching(captor.capture())
        val query = captor.value
        assertEquals(Document("usuarioId", dono), query.queryObject)
        assertEquals(40L, query.skip)
        assertEquals(21, query.limit) // Slice busca um item extra para calcular temProxima.
        val mapper = QueryMapper(converter)
        val entidade = contexto.getRequiredPersistentEntity(Chekins::class.java)
        assertEquals(Document("dataRegistro", -1).append("_id", -1), mapper.getMappedSort(query.sortObject, entidade))
    }
    @Test fun springDataConsultaIdEDonoJuntosNaMesmaOperacao() {
        val id = "000000000000000000000003"
        val dono = ObjectId("000000000000000000000001")
        assertNull(repository().findByIdAndUsuarioId(id, dono))
        val captor = ArgumentCaptor.forClass(Query::class.java)
        Mockito.verify(mongo.query(Chekins::class.java).`as`(Chekins::class.java)).matching(captor.capture())
        val entidade = contexto.getRequiredPersistentEntity(Chekins::class.java)
        val bson = QueryMapper(converter).getMappedObject(captor.value.queryObject, entidade)
        assertEquals(Document("_id", ObjectId(id)).append("usuarioId", dono), bson)
    }
}
