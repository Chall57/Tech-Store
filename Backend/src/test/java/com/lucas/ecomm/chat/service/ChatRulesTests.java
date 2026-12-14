package com.lucas.ecomm.chat.service;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class ChatRulesTests {
    @Test void rejeitaReferenciasInventadasERespostasForaDoContrato() {
        assertThatThrownBy(()->ChatService.validarPlano(new OllamaClient.Plano("RECOMENDAR",List.of("P99"),List.of()),Set.of("P0"))).hasMessageContaining("não verificáveis");
        assertThatThrownBy(()->ChatService.validarPlano(new OllamaClient.Plano("DUVIDA",List.of(),List.of("INVENTADO")),Set.of())).hasMessageContaining("não verificáveis");
        assertThatThrownBy(()->ChatService.validarPlano(new OllamaClient.Plano("FORA_ESCOPO",List.of("P0"),List.of()),Set.of("P0"))).hasMessageContaining("não verificáveis");
        assertThatCode(()->ChatService.validarPlano(new OllamaClient.Plano("DUVIDA",List.of(),List.of("RAM_SSD")),Set.of())).doesNotThrowAnyException();
    }
    @Test void interpretaOrcamentoBrasileiroSemConfundirModeloDeProdutoComPreco() {
        assertThat(ChatService.orcamento("uma gpu ate r$ 2.500,00",null)).isEqualByComparingTo("2500.00");
        assertThat(ChatService.orcamento("orcamento 2500",null)).isEqualByComparingTo("2500");
        assertThat(ChatService.orcamento("ryzen 7600",new BigDecimal("3000"))).isEqualByComparingTo("3000");
        assertThat(ChatService.alvo(ChatService.normalizar("Placa-mãe AM5"))).isEqualTo("placas-mae");
    }
    @Test void limitaConhecimentoAoAssuntoDaPergunta() {
        assertThat(ConhecimentoHardware.buscar("Qual a diferença entre RAM e SSD?")).extracting(ConhecimentoHardware.Conteudo::id).containsExactly("RAM_SSD");
        assertThat(ConhecimentoHardware.buscar("Posso trocar DDR4 por DDR5 na mesma placa-mãe?")).extracting(ConhecimentoHardware.Conteudo::id).containsExactly("DDR");
        assertThat(ConhecimentoHardware.buscar("Sugira conteúdos para planejar um upgrade de hardware")).extracting(ConhecimentoHardware.Conteudo::id).containsExactly("ATUALIZACAO");
        assertThat(ConhecimentoHardware.buscar("Pode garantir compatibilidade sem saber minha placa-mãe?")).extracting(ConhecimentoHardware.Conteudo::id).containsExactly("COMPATIBILIDADE");
        assertThat(ConhecimentoHardware.buscar("Essa peça é compatível com meu PC?")).extracting(ConhecimentoHardware.Conteudo::id).containsExactly("COMPATIBILIDADE");
        assertThat(OllamaClient.listaCodigos(List.of()).get("maxItems")).isEqualTo(0);
        assertThat(OllamaClient.listaCodigos(List.of("P0")).get("items")).isEqualTo(Map.of("type","string","enum",List.of("P0")));
    }
    @Test void reconheceDuvidasBasicasSemInventarEspecificacoes() {
        var perguntas=Map.of("O que é memória RAM?","RAM_SSD","Para que serve o processador?","CPU_GPU",
            "O que é SSD?","SSD","O que é a memória da placa de vídeo?","VRAM");
        perguntas.forEach((pergunta,id)->{
            assertThat(ConhecimentoHardware.buscar(pergunta)).extracting(ConhecimentoHardware.Conteudo::id).containsExactly(id);
        });
        assertThat(ConhecimentoHardware.buscar("Recomende um livro de romance")).isEmpty();
    }
    @Test void permiteRecusaMesmoComProdutosDisponiveisEImpedeRecomendacaoEmEsclarecimento() {
        var propriedades=(Map<?,?>)OllamaClient.esquema(List.of("P0"),List.of("RAM_SSD"),"FORA_ESCOPO").get("properties");
        assertThat(((Map<?,?>)propriedades.get("intencao")).get("enum")).isEqualTo(List.of("FORA_ESCOPO"));
        assertThat(((Map<?,?>)propriedades.get("produtos")).get("minItems")).isEqualTo(0);
        assertThat(((Map<?,?>)propriedades.get("produtos")).get("maxItems")).isEqualTo(0);
        assertThatCode(()->ChatService.validarPlano(new OllamaClient.Plano("FORA_ESCOPO",List.of(),List.of()),Set.of("P0"))).doesNotThrowAnyException();
        assertThatThrownBy(()->ChatService.validarPlano(new OllamaClient.Plano("ESCLARECER",List.of("P0"),List.of()),Set.of("P0"))).hasMessageContaining("não verificáveis");
        assertThatThrownBy(()->ChatService.validarPlano(new OllamaClient.Plano("RECOMENDAR",List.of(),List.of()),Set.of("P0"))).hasMessageContaining("não verificáveis");
    }
}
