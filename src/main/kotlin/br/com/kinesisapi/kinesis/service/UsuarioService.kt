package br.com.kinesisapi.kinesis.service

import br.com.kinesisapi.kinesis.model.Usuario
import br.com.kinesisapi.kinesis.repository.UsuarioRepository
import org.springframework.stereotype.Service
import br.com.kinesisapi.kinesis.dto.UsuarioRespostaDTO
import br.com.kinesisapi.kinesis.dto.UsuarioCadastroDTO
import br.com.kinesisapi.kinesis.exception.EmailJaCadastradoException
import br.com.kinesisapi.kinesis.model.Preferencias
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.util.Date
import java.time.Instant


@Service
class UsuarioService(
    private val usuarioRepository: UsuarioRepository
) {

    fun criarSaudacao(apelido: String): String {
        return "Olá, $apelido! Bem-vindo ao Kinesis!"
    }

    fun buscarPorId(id: String): Usuario? {
        return usuarioRepository.findById(id).orElse(null)
    }

    fun buscarRespostaPorId(id: String): UsuarioRespostaDTO? {

        val usuario = usuarioRepository.findById(id).orElse(null)

        if (usuario == null) {
            return null
        }

        return UsuarioRespostaDTO(
            id = usuario.id,
            apelido = usuario.apelido
        )
    }


    fun cadastrarUsuario(
        dados: UsuarioCadastroDTO,
        firebaseUid: String
    ): UsuarioRespostaDTO {

        require(firebaseUid.isNotBlank()) {
            "O Firebase UID é obrigatório."
        }

        // Mantenha aqui o restante do código existente.
        // 1. Organizar os dados recebidos
        val nome = dados.nome.trim()
        val apelido = dados.apelido.trim()
        val email = dados.email.trim().lowercase()
        val temaJornada = dados.temaJornada.trim()


        // 2. Validar campos obrigatórios
        require(nome.isNotBlank()) { "O nome é obrigatório." }
        require(apelido.isNotBlank()) { "O apelido é obrigatório." }
        require(temaJornada.isNotBlank()) { "O tema da jornada é obrigatório." }
        require(email.contains("@") && email.substringAfter("@").contains(".")) {
            "Informe um e-mail válido."
        }

        // 3. Verificar se o e-mail já existe

        if (usuarioRepository.findByEmail(email) != null) {
            throw EmailJaCadastradoException()
        }


        // 4. Converter e validar a data de nascimento
        val nascimento = try {
            LocalDate.parse(dados.nascimento)
        } catch (erro: DateTimeParseException) {
            throw IllegalArgumentException(
                "Use a data no formato AAAA-MM-DD."
            )
        }

        require(!nascimento.isAfter(LocalDate.now())) {
            "A data de nascimento não pode ser futura."
        }

        val tipoPerfil = dados.tipoPerfil.trim().lowercase()

        require(
            tipoPerfil in setOf("jornada_pessoal", "rede_apoio")
        ) {
            "Tipo de perfil inválido."
        }

        require(
            temaJornada in setOf("alcool", "pornografia", "ambos")
        ) {
            "Tema da jornada inválido."
        }


        // 5. Criar um usuário
        val novoUsuario = Usuario(
            id = null,
            nome = nome,
            nascimento = Date.from(
                nascimento.atStartOfDay(ZoneOffset.UTC).toInstant()
            ),
            temaJornada = temaJornada,
            tipoPerfil = tipoPerfil,
            apelido = apelido,
            email = email,
            dataCadastro = Instant.now().toString(),
            preferencias = Preferencias(
                notificacoes = true,
                tema = "claro"
            ),
            firebaseUid = firebaseUid
        )

        // 6. Salvar no MongoDB
        val usuarioSalvo = usuarioRepository.save(novoUsuario)

        // 7. Preparar a resposta
        return UsuarioRespostaDTO(
            id = usuarioSalvo.id,
            apelido = usuarioSalvo.apelido
        )
    }

    fun buscarMeuPerfil(firebaseUid: String): UsuarioRespostaDTO? {

        val usuario = usuarioRepository.findByFirebaseUid(firebaseUid)
            ?: return null

        return UsuarioRespostaDTO(
            id = usuario.id,
            apelido = usuario.apelido
        )
    }

}