package br.com.kinesisapi.kinesis.security

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse

internal object JornadaAutenticacaoErro {
    fun responder(request: HttpServletRequest, response: HttpServletResponse) {
        val caminho = request.requestURI.removePrefix(request.contextPath)
        if (caminho == "/api/jornadas" || caminho.startsWith("/api/jornadas/") ||
            caminho == "/api/checkins" || caminho.startsWith("/api/checkins/")) {
            response.status = HttpServletResponse.SC_UNAUTHORIZED
            response.characterEncoding = "UTF-8"
            response.contentType = "application/json"
            response.writer.write(
                """{"erro":"Autenticação necessária.","codigo":"NAO_AUTENTICADO"}"""
            )
        } else {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED)
        }
    }
}
