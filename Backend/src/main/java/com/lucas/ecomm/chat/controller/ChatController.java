package com.lucas.ecomm.chat.controller;
import com.lucas.ecomm.chat.dto.ChatDto.*;
import com.lucas.ecomm.chat.service.ChatService;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/clientes/{cliente}/chat")
public class ChatController {
    private final ChatService service;
    public ChatController(ChatService service) { this.service=service; }
    @GetMapping("/status") public Situacao status(@PathVariable UUID cliente,@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil) { return service.situacao(cliente,perfil); }
    @GetMapping("/conversas") public List<Resumo> listar(@PathVariable UUID cliente,@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil) { return service.listar(cliente,perfil); }
    @PostMapping("/conversas") public ResponseEntity<Conversa> criar(@PathVariable UUID cliente,@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil) {
        var c=service.criar(cliente,perfil); return ResponseEntity.created(java.net.URI.create("/api/clientes/"+cliente+"/chat/conversas/"+c.id())).body(c);
    }
    @GetMapping("/conversas/{conversa}") public Conversa consultar(@PathVariable UUID cliente,@PathVariable UUID conversa,@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil) { return service.consultar(cliente,conversa,perfil); }
    @PostMapping("/conversas/{conversa}/mensagens") public Conversa enviar(@PathVariable UUID cliente,@PathVariable UUID conversa,
        @RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil,@Valid @RequestBody Envio r) { return service.enviar(cliente,conversa,perfil,r); }
    @PutMapping("/mensagens/{mensagem}/feedback") public Feedback avaliar(@PathVariable UUID cliente,@PathVariable UUID mensagem,
        @RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil,@Valid @RequestBody Avaliacao r) { return service.avaliar(cliente,mensagem,perfil,r); }
    @GetMapping("/preferencias") public Preferencias preferencias(@PathVariable UUID cliente,@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil) { return service.consultarPreferencias(cliente,perfil); }
    @PutMapping("/preferencias") public Preferencias preferencias(@PathVariable UUID cliente,@RequestHeader(value="X-Perfil",defaultValue="VISITANTE") String perfil,@Valid @RequestBody Preferencias r) { return service.salvarPreferencias(cliente,perfil,r); }
}
