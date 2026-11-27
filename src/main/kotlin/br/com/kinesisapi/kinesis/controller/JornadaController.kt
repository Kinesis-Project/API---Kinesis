package br.com.kinesisapi.kinesis.controller

import br.com.kinesisapi.kinesis.dto.*
import br.com.kinesisapi.kinesis.service.JornadaService
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api/jornadas")
class JornadaController(private val service: JornadaService) {
    @PostMapping
    fun iniciar(authentication: Authentication?, @RequestBody entrada: IniciarJornadaDTO): ResponseEntity<JornadaAtualDTO> =
        ResponseEntity.status(201).body(service.iniciar(authentication?.name, entrada))

    @GetMapping("/atual")
    fun atual(authentication: Authentication?): JornadaAtualDTO = service.atual(authentication?.name)

    @GetMapping("/{jornadaId}/etapas/{etapaId}")
    fun etapa(authentication: Authentication?, @PathVariable jornadaId: String,
              @PathVariable etapaId: String): EtapaDetalheDTO = service.etapa(authentication?.name, jornadaId, etapaId)

    @PutMapping("/{jornadaId}/etapas/{etapaId}/conclusao")
    fun concluir(authentication: Authentication?, @PathVariable jornadaId: String,
                 @PathVariable etapaId: String, @RequestBody entrada: ConcluirEtapaDTO): JornadaAtualDTO =
        service.concluir(authentication?.name, jornadaId, etapaId, entrada)
}
