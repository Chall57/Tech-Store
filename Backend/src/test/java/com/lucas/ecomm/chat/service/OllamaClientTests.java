package com.lucas.ecomm.chat.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class OllamaClientTests {
    private final JsonMapper json=JsonMapper.builder().build();
    private String contexto() {
        return json.writeValueAsString(Map.of("pergunta","Qual DDR5 ensina meu peixe a falar?",
            "historico",List.of(Map.of("produto","Memória do histórico")),"perguntasAnteriores",List.of(),
            "catalogo",List.of(Map.of("codigo","P0","nome","Memória de teste")),
            "conteudos",List.of(Map.of("id","DDR","titulo","DDR4 e DDR5"))));
    }
    @Test void classificaSemCatalogoEDepoisGeraPlanoComIntencaoDefinidaPelaIa() throws Exception {
        var chamadas=new ArrayList<JsonNode>();
        var server=servidor(chamadas,List.of("{\"intencao\":\"FORA_ESCOPO\"}","{\"intencao\":\"FORA_ESCOPO\",\"produtos\":[],\"conteudos\":[]}"));
        try {
            var client=new OllamaClient(json,"http://127.0.0.1:"+server.getAddress().getPort(),"modelo-ajustado",10);
            var resposta=client.gerar(contexto());
            assertThat(resposta.plano().intencao()).isEqualTo("FORA_ESCOPO");
            assertThat(resposta.plano().produtos()).isEmpty();
            assertThat(chamadas).hasSize(2);
            assertThat(chamadas.getFirst().path("options").path("num_ctx").asInt())
                .isEqualTo(chamadas.get(1).path("options").path("num_ctx").asInt());
            assertThat(chamadas.getFirst().path("messages").get(1).path("content").asString())
                .contains("peixe").doesNotContain("Memória de teste","Memória do histórico");
            var formato=chamadas.get(1).path("format").path("properties");
            assertThat(formato.path("intencao").path("enum").get(0).asString()).isEqualTo("FORA_ESCOPO");
            assertThat(formato.path("produtos").path("maxItems").asInt()).isZero();
            assertThat(resposta.bruto()).contains("FORA_ESCOPO");
        } finally { server.stop(0); }
    }
    @Test void rejeitaPlanoQueDesrespeitaAClassificacaoSemCriarFallback() throws Exception {
        var chamadas=new ArrayList<JsonNode>();
        var server=servidor(chamadas,List.of("{\"intencao\":\"FORA_ESCOPO\"}","{\"intencao\":\"RECOMENDAR\",\"produtos\":[\"P0\"],\"conteudos\":[]}"));
        try {
            var client=new OllamaClient(json,"http://127.0.0.1:"+server.getAddress().getPort(),"modelo-ajustado",10);
            assertThatThrownBy(()->client.gerar(contexto())).hasMessageContaining("decisão inconsistente");
            assertThat(chamadas).hasSize(2);
        } finally { server.stop(0); }
    }
    private HttpServer servidor(List<JsonNode> chamadas,List<String> respostas) throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/api/chat",exchange->{
            var pedido=json.readTree(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            int n=chamadas.size(); chamadas.add(pedido);
            byte[] body=json.writeValueAsString(Map.of("model","modelo-ajustado","message",Map.of("content",respostas.get(n)))).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(200,body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        server.start(); return server;
    }
}
