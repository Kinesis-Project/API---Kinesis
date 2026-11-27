package br.com.kinesisapi.kinesis.exception

class ConteudoInvalidoException(mensagem: String) : RuntimeException(mensagem)

class NaoAutenticadoException : RuntimeException("Autenticação necessária.")

class PerfilNaoEncontradoException : RuntimeException("Conclua seu cadastro para acessar a comunidade.")

class AcessoNegadoException(mensagem: String) : RuntimeException(mensagem)

class PublicacaoNaoEncontradaException : RuntimeException("Publicação não encontrada.")
