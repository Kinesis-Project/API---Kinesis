
package br.com.kinesisapi.kinesis.security

import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter

@Configuration
class SecurityConfig(
    private val tokenService: FirebaseTokenService
) {

    @Bean
    fun securityFilterChain(
        http: HttpSecurity
    ): SecurityFilterChain {
        http
            .csrf { it.disable() }
            .sessionManagement {
                it.sessionCreationPolicy(
                    SessionCreationPolicy.STATELESS
                )
            }
            .formLogin { it.disable() }
            .httpBasic { it.disable() }
            .exceptionHandling {
                it.authenticationEntryPoint { request, response, _ ->
                    JornadaAutenticacaoErro.responder(request, response)
                }
            }
            .authorizeHttpRequests { regras ->

                regras.requestMatchers(
                    HttpMethod.GET,
                    "/api/status",
                    "/api/usuarios/status"
                ).permitAll()

                regras.requestMatchers(
                    HttpMethod.GET,
                    "/api/auth/me"
                ).authenticated()
                regras.requestMatchers(
                    HttpMethod.GET,
                    "/api/usuarios/me"
                ).authenticated()

                regras.requestMatchers(
                    HttpMethod.POST,
                    "/api/usuarios/me"
                ).authenticated()

                regras.requestMatchers("/api/jornadas", "/api/jornadas/**").authenticated()

                // Comunidade: toda operação exige token Firebase válido.
                regras.requestMatchers("/api/publicacoes", "/api/publicacoes/**").authenticated()
                regras.requestMatchers("/api/comentarios/**").authenticated()

                regras.requestMatchers("/api/checkins", "/api/checkins/**").authenticated()

                // As demais rotas continuam bloqueadas
                regras.anyRequest().denyAll()
            }
            .addFilterBefore(
                FirebaseAuthenticationFilter(tokenService),
                UsernamePasswordAuthenticationFilter::class.java
            )

        return http.build()
    }
}
