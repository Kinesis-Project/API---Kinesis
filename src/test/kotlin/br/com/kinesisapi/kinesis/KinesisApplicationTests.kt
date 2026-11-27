package br.com.kinesisapi.kinesis

import br.com.kinesisapi.kinesis.controller.JornadaController
import br.com.kinesisapi.kinesis.repository.JornadaRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.mongodb.client.MongoClient
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.ApplicationContext
import org.springframework.security.web.SecurityFilterChain
import org.springframework.test.context.bean.override.mockito.MockitoBean
import kotlin.test.assertNotNull

@SpringBootTest(properties = [
    "spring.mongodb.uri=mongodb://localhost:27017/kinesis_context_test",
    "firebase.project-id=kinesis-test"
])
class KinesisApplicationTests {
    // Simulações somente neste teste de montagem; nenhum token real ou ADC é usado.
    @MockitoBean lateinit var firebaseApp: FirebaseApp
    @MockitoBean lateinit var firebaseAuth: FirebaseAuth
    @MockitoBean lateinit var mongoClient: MongoClient
    @Autowired lateinit var context: ApplicationContext

    @Test
    fun contextLoads() {
        assertNotNull(context.getBean(JornadaController::class.java))
        assertNotNull(context.getBean(JornadaRepository::class.java))
        assertNotNull(context.getBean(SecurityFilterChain::class.java))
    }
}
