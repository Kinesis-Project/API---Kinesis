package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.ErroResponse
import br.com.kinesisapi.kinesis.exception.AcessoNegadoException
import br.com.kinesisapi.kinesis.exception.ComentarioNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.ConteudoInvalidoException
import br.com.kinesisapi.kinesis.exception.NaoAutenticadoException
import br.com.kinesisapi.kinesis.exception.PerfilNaoEncontradoException
import br.com.kinesisapi.kinesis.exception.PublicacaoNaoEncontradaException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.ErrorResponse as SpringErrorResponse
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

/**
 * Converte erros das rotas da comunidade (publicações e comentários) em respostas padronizadas
 * ({"erro": "...", "codigo": "..."}), sem expor stack trace nem detalhes internos.
 */
@RestControllerAdvice(assignableTypes = [PublicacaoController::class, ComentarioController::class])
class PublicacaoExceptionHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validacao(e: MethodArgumentNotValidException) = erro(
        HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS",
        e.bindingResult.fieldErrors.firstOrNull()?.defaultMessage ?: "Dados inválidos.",
    )

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun corpoInvalido(e: HttpMessageNotReadableException) =
        erro(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", "Corpo da requisição inválido.")

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun parametroInvalido(e: MethodArgumentTypeMismatchException) =
        erro(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", "Parâmetro inválido: ${e.name}.")

    @ExceptionHandler(ConteudoInvalidoException::class)
    fun conteudoInvalido(e: ConteudoInvalidoException) = erro(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", e.message)

    @ExceptionHandler(NaoAutenticadoException::class)
    fun naoAutenticado(e: NaoAutenticadoException) = erro(HttpStatus.UNAUTHORIZED, "NAO_AUTENTICADO", e.message)

    @ExceptionHandler(PerfilNaoEncontradoException::class)
    fun perfilNaoEncontrado(e: PerfilNaoEncontradoException) =
        erro(HttpStatus.NOT_FOUND, "PERFIL_NAO_ENCONTRADO", e.message)

    @ExceptionHandler(AcessoNegadoException::class)
    fun acessoNegado(e: AcessoNegadoException) = erro(HttpStatus.FORBIDDEN, "ACESSO_NEGADO", e.message)

    @ExceptionHandler(PublicacaoNaoEncontradaException::class)
    fun naoEncontrada(e: PublicacaoNaoEncontradaException) =
        erro(HttpStatus.NOT_FOUND, "PUBLICACAO_NAO_ENCONTRADA", e.message)

    @ExceptionHandler(ComentarioNaoEncontradoException::class)
    fun comentarioNaoEncontrado(e: ComentarioNaoEncontradoException) =
        erro(HttpStatus.NOT_FOUND, "COMENTARIO_NAO_ENCONTRADO", e.message)

    /**
     * Demais erros: exceções do próprio Spring MVC (405, 415...) mantêm o status correto;
     * qualquer outra falha vira 500 com mensagem genérica, e o detalhe fica só no log.
     */
    @ExceptionHandler(Exception::class)
    fun inesperado(e: Exception): ResponseEntity<ErroResponse> {
        if (e is SpringErrorResponse) {
            val status = HttpStatus.resolve(e.statusCode.value()) ?: HttpStatus.BAD_REQUEST
            return erro(status, "REQUISICAO_INVALIDA", "Requisição inválida.")
        }
        log.error("Erro inesperado nas rotas da comunidade", e)
        return erro(HttpStatus.INTERNAL_SERVER_ERROR, "ERRO_INTERNO", "Não foi possível concluir a operação.")
    }

    private fun erro(status: HttpStatus, codigo: String, mensagem: String?) =
        ResponseEntity.status(status).body(ErroResponse(mensagem ?: status.reasonPhrase, codigo))
}
