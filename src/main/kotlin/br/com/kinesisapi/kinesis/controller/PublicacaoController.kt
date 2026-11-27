package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.CriarPublicacaoRequest
import br.com.kinesisapi.kinesis.dto.PaginaResponse
import br.com.kinesisapi.kinesis.dto.PublicacaoResponse
import br.com.kinesisapi.kinesis.service.PublicacaoService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

/**
 * Rotas de publicações da comunidade.
 *
 * Identidade: vem exclusivamente do token Firebase verificado pelo Spring Security
 * (authentication.name = Firebase UID). Headers ou campos JSON enviados pelo cliente
 * nunca definem quem é o autor.
 */
@RestController
@RequestMapping("/api/publicacoes")
class PublicacaoController(
    private val publicacaoService: PublicacaoService,
) {

    @PostMapping
    fun criar(
        authentication: Authentication?,
        @Valid @RequestBody request: CriarPublicacaoRequest,
    ): ResponseEntity<PublicacaoResponse> {
        val criada = publicacaoService.criar(authentication?.name, request.texto)
        return ResponseEntity.created(URI.create("/api/publicacoes/${criada.id}")).body(criada)
    }

    @GetMapping
    fun listarFeed(
        authentication: Authentication?,
        @RequestParam(defaultValue = "0") pagina: Int,
        @RequestParam(defaultValue = "20") tamanho: Int,
    ): PaginaResponse<PublicacaoResponse> = publicacaoService.listarFeed(authentication?.name, pagina, tamanho)

    @GetMapping("/minhas")
    fun listarMinhas(
        authentication: Authentication?,
        @RequestParam(defaultValue = "0") pagina: Int,
        @RequestParam(defaultValue = "20") tamanho: Int,
    ): PaginaResponse<PublicacaoResponse> = publicacaoService.listarMinhas(authentication?.name, pagina, tamanho)

    @GetMapping("/{id}")
    fun buscarPorId(
        authentication: Authentication?,
        @PathVariable id: String,
    ): PublicacaoResponse = publicacaoService.buscarPorId(authentication?.name, id)

    @PostMapping("/{id}/apoios")
    fun apoiar(
        authentication: Authentication?,
        @PathVariable id: String,
    ): PublicacaoResponse = publicacaoService.apoiar(authentication?.name, id)

    @PutMapping("/{id}")
    fun editar(
        authentication: Authentication?,
        @PathVariable id: String,
        @Valid @RequestBody request: CriarPublicacaoRequest,
    ): PublicacaoResponse = publicacaoService.editar(authentication?.name, id, request.texto)

    @DeleteMapping("/{id}/apoios")
    fun retirarApoio(
        authentication: Authentication?,
        @PathVariable id: String,
    ): PublicacaoResponse = publicacaoService.retirarApoio(authentication?.name, id)

    @DeleteMapping("/{id}")
    fun remover(
        authentication: Authentication?,
        @PathVariable id: String,
    ): ResponseEntity<Void> {
        publicacaoService.remover(authentication?.name, id)
        return ResponseEntity.noContent().build()
    }
}
