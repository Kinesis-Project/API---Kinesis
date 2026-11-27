package br.com.kinesisapi.kinesis.exception

class JornadaException(val httpStatus: Int, val codigo: String, mensagem: String) : RuntimeException(mensagem)
