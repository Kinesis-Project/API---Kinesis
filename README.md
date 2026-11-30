# Kínesis

**Apoio para seguir e coragem pra começar.**

O Kínesis é um aplicativo Android desenvolvido no PROA para apoiar pessoas que enfrentam dependência e aproximá-las de sua rede de apoio. O projeto nasceu de conversas com pessoas em recuperação e familiares. Neste repositório está a API que o aplicativo usa para acompanhar jornadas, registrar check-ins e participar da comunidade.

## O que a API oferece

| Módulo | Como aparece no app |
| --- | --- |
| Perfil | Associa a conta autenticada pelo Firebase ao perfil do participante. |
| Jornadas | Permite iniciar uma trilha, consultar a etapa atual e concluir tarefas em sequência. |
| Check-ins | Registra a intensidade de 0 a 10 e uma observação opcional. Cada participante pode consultar o próprio histórico. |
| Publicações | Permite publicar, editar os próprios textos e dar ou retirar apoio em publicações da comunidade. |
| Comentários | Permite conversar nas publicações. O autor pode editar seu comentário, e tanto ele quanto o autor da publicação podem removê-lo. |

## Desenvolvimento local

A API usa Kotlin, Spring Boot, MongoDB e Firebase Authentication. O aplicativo Android usa Jetpack Compose.

1. Instale o JDK 21 e abra a raiz deste repositório.
2. Configure a variável de ambiente `MONGODB_URI` com a URI do banco de desenvolvimento. Para usar as rotas autenticadas, configure também as credenciais de desenvolvimento do Firebase no ambiente.
3. No PowerShell, inicie a API com `.\gradlew.bat bootRun`. No Linux ou macOS, use `bash ./gradlew bootRun`.
4. Use `http://localhost:8080` como endereço local. Envie o ID token do Firebase no cabeçalho `Authorization: Bearer <ID_TOKEN>` nas requisições autenticadas.

Para executar os testes e gerar o build no PowerShell:

```powershell
.\gradlew.bat clean test build
```

## Exemplo de check-in

Envie um `POST /api/checkins` com `Content-Type: application/json`, o cabeçalho de autenticação e um corpo como este:

```json
{
  "intensidade": 4,
  "observacao": "Conversei com alguém da minha rede de apoio."
}
```

A API responde com `201 Created`. Para consultar os registros da conta autenticada, use `GET /api/checkins?page=0&size=20`.

## Como contribuir

Crie uma branch a partir da `main` atualizada. Abra um pull request descrevendo a mudança e os testes realizados. Use dados fictícios nos exemplos e mantenha tokens, credenciais e URIs privadas fora do repositório.
