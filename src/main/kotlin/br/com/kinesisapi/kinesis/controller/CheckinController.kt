package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.checkin.*
import br.com.kinesisapi.kinesis.service.CheckinErro
import br.com.kinesisapi.kinesis.service.CheckinService
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.*
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import tools.jackson.databind.JsonNode

@RestController
@RequestMapping("/api/checkins")
class CheckinController(private val service: CheckinService) {
    @PostMapping
    fun criar(authentication: Authentication?, @RequestBody corpo: JsonNode): ResponseEntity<CheckinRegistro> =
        ResponseEntity.status(201).body(service.criar(authentication?.name, CheckinEntrada.ler(corpo)))

    @GetMapping
    fun listar(authentication: Authentication?, @RequestParam(required = false) page: String?,
        @RequestParam(required = false) size: String?) = service.listar(authentication?.name,
            inteiro(page, 0), inteiro(size, 20))

    private fun inteiro(valor: String?, padrao: Int): Int {
        if (valor == null) return padrao
        if (!valor.matches(Regex("[0-9]+"))) throw CheckinErro.dadosInvalidos()
        return valor.toIntOrNull() ?: throw CheckinErro.dadosInvalidos()
    }

    @GetMapping("/{id}")
    fun consultar(authentication: Authentication?, @PathVariable id: String) = service.consultar(authentication?.name, id)
}

@RestControllerAdvice(assignableTypes = [CheckinController::class])
class CheckinExceptionHandler {
    @ExceptionHandler(CheckinErro::class)
    fun tratar(erro: CheckinErro): ResponseEntity<CheckinErroResposta> = ResponseEntity.status(erro.status)
        .body(CheckinErroResposta(requireNotNull(erro.message), erro.codigo))

    @ExceptionHandler(HttpMessageNotReadableException::class, MethodArgumentTypeMismatchException::class)
    fun entradaInvalida(): ResponseEntity<CheckinErroResposta> = tratar(CheckinErro.dadosInvalidos())
}
