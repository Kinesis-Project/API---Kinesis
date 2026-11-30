package br.com.kinesisapi.kinesis.checkin

import br.com.kinesisapi.kinesis.model.Chekins
import br.com.kinesisapi.kinesis.model.Jornada
import org.bson.Document
import org.bson.types.ObjectId
import org.junit.jupiter.api.Test
import org.springframework.data.mongodb.core.convert.*
import org.springframework.data.mongodb.core.mapping.MongoMappingContext
import java.util.Date
import kotlin.test.*

class CheckinPersistenciaTest {
    private fun converter(): MappingMongoConverter {
        val conversions = MongoCustomConversions.create { }
        val context = MongoMappingContext()
        context.setSimpleTypeHolder(conversions.simpleTypeHolder)
        context.setInitialEntitySet(setOf(Chekins::class.java, Jornada::class.java))
        context.afterPropertiesSet()
        return MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context).also {
            it.setCustomConversions(conversions); it.afterPropertiesSet()
        }
    }
    @Test fun documentoLegadoSemJornadaIdContinuaLegivelSemModificarHistorico() {
        val doc = Document("_id", ObjectId("000000000000000000000001"))
            .append("usuarioId", ObjectId("000000000000000000000002"))
            .append("sentimento", "ansioso").append("intensidade", 1).append("observacao", "Histórico fictício").append("dataRegistro", Date(0))
        val original = doc.toJson()
        val converter = converter()
        val registro = converter.read(Chekins::class.java, doc)
        assertNull(registro.jornadaId)
        assertEquals("Histórico fictício", registro.observacao)
        assertEquals(Date(0), registro.dataRegistro)
        assertEquals(original, doc.toJson())
        val fixture = CheckinFixture()
        fixture.repo.dados[requireNotNull(registro.id)] = registro
        val resposta = fixture.get("/${registro.id}", "uid-b")
        assertEquals(200, resposta.status)
        assertTrue(fixture.mapper.readTree(resposta.contentAsString)["jornadaId"].isNull)
        assertEquals("checkins", converter.mappingContext.getRequiredPersistentEntity(Chekins::class.java).collection)
    }
    @Test fun novoDocumentoMantemDonoObjectIdDataBsonEVinculoString() {
        val c = converter()
        val registro = Chekins("000000000000000000000003", ObjectId("000000000000000000000002"),
            10, "Teste", Date(123), "000000000000000000000004")
        val doc = Document()
        c.write(registro, doc)
        assertIs<Date>(doc["dataRegistro"])
        assertIs<ObjectId>(doc["usuarioId"])
        assertEquals(registro.jornadaId, doc["jornadaId"])
        assertEquals(registro, c.read(Chekins::class.java, doc))
    }
}
