package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.CriarPublicacaoRequest
import br.com.kinesisapi.kinesis.dto.PaginaResponse
import br.com.kinesisapi.kinesis.dto.PublicacaoResponse
import br.com.kinesisapi.kinesis.service.PublicacaoService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

/**
 * Rotas de publicações da comunidade.
 *
 * IDENTIFICAÇÃO TEMPORÁRIA: o usuário é identificado pelo header X-Usuario-Id.
 * Esse header pode ser forjado por qualquer cliente; ele só deve ser usado até a
 * API ter autenticação (JWT). Quando houver, basta trocar a leitura do header
 * pelo ID vindo do token. O service não precisa mudar.
 */
@RestController
@RequestMapping("/api/publicacoes")
class PublicacaoController(
    private val publicacaoService: PublicacaoService,
) {

    companion object {
        const val HEADER_USUARIO = "X-Usuario-Id"
    }

    @PostMapping
    fun criar(
        @RequestHeader(HEADER_USUARIO, required = false) usuarioId: String?,
        @Valid @RequestBody request: CriarPublicacaoRequest,
    ): ResponseEntity<PublicacaoResponse> {
        val criada = publicacaoService.criar(usuarioId, request.texto)
        return ResponseEntity.created(URI.create("/api/publicacoes/${criada.id}")).body(criada)
    }

    @GetMapping
    fun listarFeed(
        @RequestHeader(HEADER_USUARIO, required = false) usuarioId: String?,
        @RequestParam(defaultValue = "0") pagina: Int,
        @RequestParam(defaultValue = "20") tamanho: Int,
    ): PaginaResponse<PublicacaoResponse> = publicacaoService.listarFeed(usuarioId, pagina, tamanho)

    @GetMapping("/minhas")
    fun listarMinhas(
        @RequestHeader(HEADER_USUARIO, required = false) usuarioId: String?,
        @RequestParam(defaultValue = "0") pagina: Int,
        @RequestParam(defaultValue = "20") tamanho: Int,
    ): PaginaResponse<PublicacaoResponse> = publicacaoService.listarMinhas(usuarioId, pagina, tamanho)

    @GetMapping("/{id}")
    fun buscarPorId(
        @RequestHeader(HEADER_USUARIO, required = false) usuarioId: String?,
        @PathVariable id: String,
    ): PublicacaoResponse = publicacaoService.buscarPorId(usuarioId, id)

    @PostMapping("/{id}/apoios")
    fun apoiar(
        @RequestHeader(HEADER_USUARIO, required = false) usuarioId: String?,
        @PathVariable id: String,
    ): PublicacaoResponse = publicacaoService.apoiar(usuarioId, id)

    @DeleteMapping("/{id}")
    fun remover(
        @RequestHeader(HEADER_USUARIO, required = false) usuarioId: String?,
        @PathVariable id: String,
    ): ResponseEntity<Void> {
        publicacaoService.remover(usuarioId, id)
        return ResponseEntity.noContent().build()
    }
}
