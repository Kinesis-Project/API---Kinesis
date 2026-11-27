package br.com.kinesisapi.kinesis.security

import com.google.firebase.auth.FirebaseAuth
import org.springframework.stereotype.Service

@Service
class FirebaseTokenService(
    private val firebaseAuth: FirebaseAuth
) {

    fun verificarEObterUid(idToken: String): String {

        require(idToken.isNotBlank()) {
            "Token não informado."
        }

        val tokenVerificado = firebaseAuth.verifyIdToken(idToken)

        return tokenVerificado.uid
    }
}
