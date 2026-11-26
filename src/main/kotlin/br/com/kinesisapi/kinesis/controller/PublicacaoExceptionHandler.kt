package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.ErroResponse
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ComentarioNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.ConteudoInvalidoException
import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

/**
 * Converte erros das rotas de publicação e de comentários em respostas padronizadas ({"erro": "..."}),
 * sem expor stack trace nem detalhes internos.
 */
@RestControllerAdvice(assignableTypes = [PublicacaoController::class, ComentarioController::class])
class PublicacaoExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validacao(e: MethodArgumentNotValidException) =
        erro(HttpStatus.BAD_REQUEST, e.bindingResult.fieldErrors.firstOrNull()?.defaultMessage ?: "Dados inválidos.")

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun corpoInvalido(e: HttpMessageNotReadableException) =
        erro(HttpStatus.BAD_REQUEST, "Corpo da requisição inválido.")

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun parametroInvalido(e: MethodArgumentTypeMismatchException) =
        erro(HttpStatus.BAD_REQUEST, "Parâmetro inválido: ${e.name}.")

    @ExceptionHandler(ConteudoInvalidoException::class)
    fun conteudoInvalido(e: ConteudoInvalidoException) = erro(HttpStatus.BAD_REQUEST, e.message)

    @ExceptionHandler(NaoAutenticadoException::class)
    fun naoAutenticado(e: NaoAutenticadoException) = erro(HttpStatus.UNAUTHORIZED, e.message)

    @ExceptionHandler(AcessoNegadoException::class)
    fun acessoNegado(e: AcessoNegadoException) = erro(HttpStatus.FORBIDDEN, e.message)

    @ExceptionHandler(PublicacaoNaoEncontradaException::class)
    fun naoEncontrada(e: PublicacaoNaoEncontradaException) = erro(HttpStatus.NOT_FOUND, e.message)

    @ExceptionHandler(ComentarioNaoEncontradoException::class)
    fun comentarioNaoEncontrado(e: ComentarioNaoEncontradoException) = erro(HttpStatus.NOT_FOUND, e.message)

    private fun erro(status: HttpStatus, mensagem: String?) =
        ResponseEntity.status(status).body(ErroResponse(mensagem ?: status.reasonPhrase))
}
