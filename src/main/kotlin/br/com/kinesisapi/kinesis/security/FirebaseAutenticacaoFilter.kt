
package br.com.kinesisapi.kinesis.security

import com.google.firebase.auth.FirebaseAuthException
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

class FirebaseAuthenticationFilter(
    private val tokenService: FirebaseTokenService
) : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val authorization =
            request.getHeader(HttpHeaders.AUTHORIZATION)

        // Sem token: deixa o Spring Security decidir o acesso
        if (authorization == null) {
            filterChain.doFilter(request, response)
            return
        }

        if (!authorization.startsWith("Bearer ", ignoreCase = true)) {
            JornadaAutenticacaoErro.responder(request, response)
            return
        }

        val idToken = authorization.substring(7).trim()

        if (idToken.isBlank()) {
            JornadaAutenticacaoErro.responder(request, response)
            return
        }

        val uid = try {
            tokenService.verificarEObterUid(idToken)
        } catch (erro: FirebaseAuthException) {
            JornadaAutenticacaoErro.responder(request, response)
            return
        } catch (erro: IllegalArgumentException) {
            JornadaAutenticacaoErro.responder(request, response)
            return
        }

        val authentication =
            UsernamePasswordAuthenticationToken(
                uid,
                null,
                emptyList()
            )

        val context = SecurityContextHolder.createEmptyContext()
        context.authentication = authentication
        SecurityContextHolder.setContext(context)

        try {
            filterChain.doFilter(request, response)
        } finally {
            SecurityContextHolder.clearContext()
        }
    }
}
