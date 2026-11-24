package br.com.kinesisapi.kinesis.exception

class ConteudoInvalidoException(mensagem: String) : RuntimeException(mensagem)

class NaoAutenticadoException : RuntimeException("Usuário não identificado.")

class AcessoNegadoException(mensagem: String) : RuntimeException(mensagem)

class PublicacaoNaoEncontradaException : RuntimeException("Publicação não encontrada.")
