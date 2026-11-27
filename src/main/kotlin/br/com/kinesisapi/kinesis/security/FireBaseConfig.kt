package br.com.kinesisapi.kinesis.security

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.beans.factory.annotation.Value
import com.google.firebase.auth.FirebaseAuth
@Configuration
class FirebaseConfig {

    @Bean
    fun firebaseApp(
        @Value("\${firebase.project-id}") projectId: String
    ): FirebaseApp {

        val options = FirebaseOptions.builder()
            .setCredentials(
                GoogleCredentials.getApplicationDefault()
            )
            .setProjectId(projectId)
            .build()

        return FirebaseApp.getApps().firstOrNull()
            ?: FirebaseApp.initializeApp(options)
    }

    @Bean
    fun firebaseAuth(firebaseApp: FirebaseApp): FirebaseAuth {
        return FirebaseAuth.getInstance(firebaseApp)
    }

}
