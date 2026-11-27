package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.JornadaErroDTO
import br.com.kinesisapi.kinesis.exception.JornadaException
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

@RestControllerAdvice(assignableTypes = [JornadaController::class])
class JornadaExceptionHandler {
    @ExceptionHandler(JornadaException::class)
    fun dominio(erro: JornadaException): ResponseEntity<JornadaErroDTO> =
        ResponseEntity.status(erro.httpStatus).body(JornadaErroDTO(requireNotNull(erro.message), erro.codigo))

    @ExceptionHandler(HttpMessageNotReadableException::class, MethodArgumentTypeMismatchException::class)
    fun entrada(): ResponseEntity<JornadaErroDTO> = ResponseEntity.badRequest()
        .body(JornadaErroDTO("Dados da requisição inválidos.", "DADOS_INVALIDOS"))

    @ExceptionHandler(Exception::class)
    fun inesperado(): ResponseEntity<JornadaErroDTO> = ResponseEntity.internalServerError()
        .body(JornadaErroDTO("Não foi possível concluir a operação.", "ERRO_INTERNO"))
}
