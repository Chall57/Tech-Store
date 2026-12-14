package com.lucas.ecomm.chat.controller;
import com.lucas.ecomm.chat.service.ChatDatasetService;
import com.lucas.ecomm.chat.service.ChatTreinamentoService;
import com.lucas.ecomm.chat.dto.TreinamentoChatDto.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/admin/chat")
public class ChatTreinamentoController {
    private final ChatDatasetService service;
    private final ChatTreinamentoService treinamentos;
    public ChatTreinamentoController(ChatDatasetService service,ChatTreinamentoService treinamentos) { this.service=service;this.treinamentos=treinamentos; }
    @GetMapping("/dataset") public Map<String,Object> dataset(@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil) { return service.exportar(perfil); }
    @PutMapping("/feedbacks/{id}/revisao") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revisar(@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil,@PathVariable UUID id,@RequestBody @Valid Curadoria r) { treinamentos.revisar(perfil,id,r); }
    @GetMapping("/treinamentos") public List<Map<String,Object>> listar(@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil) { return treinamentos.listar(perfil); }
    @PostMapping("/treinamentos") public Map<String,Object> preparar(@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil,@RequestBody @Valid Preparacao r) { return treinamentos.preparar(perfil,r); }
    @PutMapping("/treinamentos/{versao}/resultado") public Map<String,Object> resultado(@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil,@PathVariable String versao,@RequestBody @Valid Resultado r) { return treinamentos.registrarResultado(perfil,versao,r); }
}
