package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.ComentarioResponse
import br.com.kinesisapi.kinesis.dto.PaginaResponse
import br.com.kinesisapi.kinesis.dto.SalvarComentarioRequest
import br.com.kinesisapi.kinesis.service.ComentarioService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

/**
 * Rotas de comentários.
 * Criar e listar ficam sob a publicação; editar e remover usam o ID do próprio comentário.
 *
 * IDENTIFICAÇÃO TEMPORÁRIA: mesmo header X-Usuario-Id das publicações (ver PublicacaoController).
 */
@RestController
@RequestMapping("/api")
class ComentarioController(
    private val comentarioService: ComentarioService,
) {

    @PostMapping("/publicacoes/{publicacaoId}/comentarios")
    fun criar(
        @RequestHeader(PublicacaoController.HEADER_USUARIO, required = false) usuarioId: String?,
        @PathVariable publicacaoId: String,
        @Valid @RequestBody request: SalvarComentarioRequest,
    ): ResponseEntity<ComentarioResponse> {
        val criado = comentarioService.criar(usuarioId, publicacaoId, request.texto)
        return ResponseEntity.created(URI.create("/api/comentarios/${criado.id}")).body(criado)
    }

    @GetMapping("/publicacoes/{publicacaoId}/comentarios")
    fun listar(
        @RequestHeader(PublicacaoController.HEADER_USUARIO, required = false) usuarioId: String?,
        @PathVariable publicacaoId: String,
        @RequestParam(defaultValue = "0") pagina: Int,
        @RequestParam(defaultValue = "20") tamanho: Int,
    ): PaginaResponse<ComentarioResponse> = comentarioService.listar(usuarioId, publicacaoId, pagina, tamanho)

    @PutMapping("/comentarios/{id}")
    fun editar(
        @RequestHeader(PublicacaoController.HEADER_USUARIO, required = false) usuarioId: String?,
        @PathVariable id: String,
        @Valid @RequestBody request: SalvarComentarioRequest,
    ): ComentarioResponse = comentarioService.editar(usuarioId, id, request.texto)

    @DeleteMapping("/comentarios/{id}")
    fun remover(
        @RequestHeader(PublicacaoController.HEADER_USUARIO, required = false) usuarioId: String?,
        @PathVariable id: String,
    ): ResponseEntity<Void> {
        comentarioService.remover(usuarioId, id)
        return ResponseEntity.noContent().build()
    }
}
