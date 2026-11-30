# Check-ins V1 — integração Android

Contrato aprovado: [cartão de Check-ins](https://trello.com/c/gpx7hquL/52-implementar-service-e-controller-de-check-ins).

Todas as chamadas usam `Authorization: Bearer <ID_TOKEN_FIREBASE>`.
O token deve ser um ID token do Firebase Authentication do mesmo projeto do backend.
O perfil MongoDB precisa estar cadastrado e associado ao Firebase UID.
Não envie identificadores de usuário, data ou jornada no corpo.

## Registrar um momento

```http
POST /api/checkins
Authorization: Bearer <ID_TOKEN_FIREBASE>
Content-Type: application/json

{"intensidade":7,"observacao":"A vontade aumentou depois do trabalho."}
```

Resposta `201 Created` fictícia:

```json
{
  "id":"692c3aa21000000000000001",
  "intensidade":7,
  "observacao":"A vontade aumentou depois do trabalho.",
  "dataRegistro":"2026-11-30T13:45:00.000Z",
  "jornadaId":"692c3aa21000000000000002"
}
```

Entrada mínima: `{"intensidade":0}`. Somente inteiros JSON entre 0 e 10 são aceitos;
`"7"`, `7.0`, `null` e ausência são inválidos. Observação ausente, nula ou só com
espaços retorna `""`. O texto é limpo nas pontas e aceita até 500 pontos de código
Unicode (um emoji simples conta como um), sem truncamento. Campos extras são rejeitados.

O vínculo é definido na criação: jornada atual ativa gera seu ID; ausência ou conclusão
(inclusive legada) gera `"jornadaId":null`. Esse campo sempre aparece na resposta.
O vínculo salvo permanece igual após encerrar ou iniciar outra jornada.
Dois registros no mesmo dia são permitidos. Check-ins não alteram XP, etapas ou progresso.

## Histórico e detalhes

```http
GET /api/checkins?page=0&size=20
Authorization: Bearer <ID_TOKEN_FIREBASE>
```

Resposta `200 OK` fictícia:

```json
{
  "itens":[{
    "id":"692c3aa21000000000000001",
    "intensidade":7,
    "observacao":"A vontade aumentou depois do trabalho.",
    "dataRegistro":"2026-11-30T13:45:00.000Z",
    "jornadaId":"692c3aa21000000000000002"
  }],
  "page":0,
  "size":20,
  "temProxima":false
}
```

Padrões: `page=0`, `size=20`. Página inteira não negativa; tamanho inteiro de 1 a 100.
Ordenação: data decrescente e, em empate, ID decrescente. A paginação ocorre no MongoDB,
filtrando pelo dono, e busca um item extra para calcular `temProxima`.
O Android deve avançar `page` enquanto `temProxima` for `true`.

Página vazia ou além do fim retorna `200` e mantém os parâmetros:

```json
{"itens":[],"page":3,"size":10,"temProxima":false}
```

```http
GET /api/checkins/692c3aa21000000000000001
Authorization: Bearer <ID_TOKEN_FIREBASE>
```

Resposta `200`: o mesmo formato de registro do POST. As duas consultas exibem somente
registros próprios. Não há rotas de edição ou exclusão na V1.

## Modelos Kotlin para o Android

Exemplo de estrutura de dados para adaptar ao cliente HTTP já usado pelo aplicativo:

```kotlin
data class CheckinEntrada(val intensidade: Int, val observacao: String? = null)
data class CheckinRegistro(
    val id: String,
    val intensidade: Int,
    val observacao: String,
    val dataRegistro: String, // ISO 8601 UTC; converter para horário local na exibição.
    val jornadaId: String?
)
data class CheckinPagina(
    val itens: List<CheckinRegistro>,
    val page: Int,
    val size: Int,
    val temProxima: Boolean
)
data class ErroApi(val erro: String, val codigo: String)
```

## Erros

Sempre há `erro` e `codigo`; use `codigo` para decidir o comportamento do aplicativo.

| HTTP | Código | Tratamento no Android |
|---|---|---|
| 400 | DADOS_INVALIDOS | Conferir corpo, ID hexadecimal de 24 caracteres ou paginação. |
| 401 | NAO_AUTENTICADO | Renovar autenticação/token antes de tentar novamente. |
| 404 | PERFIL_NAO_ENCONTRADO | Concluir cadastro do perfil. |
| 404 | CHECKIN_NAO_ENCONTRADO | Exibir registro indisponível. |

Resposta idêntica para registro inexistente e registro de outra pessoa:

```json
{"erro":"Check-in não encontrado.","codigo":"CHECKIN_NAO_ENCONTRADO"}
```

Token ausente, inválido ou vencido é recusado pela cadeia de segurança:

```json
{"erro":"Autenticação necessária.","codigo":"NAO_AUTENTICADO"}
```

## Validação e pendências externas

Executar com JDK 21 no Windows:

```powershell
.\gradlew.bat test build
```

Os testes de Check-ins usam perfis e registros fictícios, Firebase simulado e operações
Mongo simuladas. Cobrem JSON pelo controller, segurança pela cadeia real do Spring,
isolamento entre contas, paginação do repository Spring Data, vínculo histórico e
conversão BSON de documentos legados. Nenhuma credencial real é necessária nesses testes.

No Atlas, use o banco `kinesis` e a coleção `checkins`. Na aba Validation, preserve
a regra existente e faça duas alterações: remova `sentimento` da lista `required`
(mantenha a propriedade como string) e altere o mínimo de `intensidade` de 1 para 0.
Mantenha o máximo 10. O esquema observado admite propriedades adicionais e
`jornadaId` permanece opcional. A atualização do backend não altera o Atlas.

Valide com uma conta fictícia sem jornada: envie `{"intensidade":0}` ao POST,
confira o 201 e o documento em `kinesis.checkins`. Repita com uma jornada ativa
e confira o ID da jornada. Consulte um registro legado sem esse campo no histórico.

Também falta a execução integrada Android + Firebase real + banco de desenvolvimento.
Não compartilhar arquivos de credenciais nem usar dados pessoais nos testes.

Resultado desta entrega: `clean test build` aprovado com JDK 21; 138 testes executados,
sem falhas ou erros, incluindo 22 testes de Check-ins. Dez testes de integração
de Publicações/Comentários foram ignorados porque `KINESIS_IT_MONGODB_URI` não está
configurada. Esses dez testes não foram declarados como aprovados.
