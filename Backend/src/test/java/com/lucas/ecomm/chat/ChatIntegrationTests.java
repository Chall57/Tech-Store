package com.lucas.ecomm.chat;

import com.lucas.ecomm.chat.service.OllamaClient;
import com.lucas.ecomm.shared.api.RegraException;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("integration") @Transactional
@EnabledIfEnvironmentVariable(named="RUN_DB_TESTS",matches="true")
class ChatIntegrationTests extends com.lucas.ecomm.support.IntegracaoPostgres {
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired JsonMapper json;
    @MockitoBean OllamaClient ollama;
    String cliente() {
        UUID id=UUID.randomUUID();
        jdbc.update("""
            INSERT INTO clientes(id,nome,genero,data_nascimento,cpf,email,tipo_telefone,ddd,telefone,senha_hash)
            VALUES(?,'Cliente Chat','Masculino','1998-06-15',?,?,'Celular','11','987654321',?)
            """,id,com.lucas.ecomm.support.DadosIntegracao.novoCpf(),"chat-"+id+"@techstore.test",new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(4).encode("Teste@2026"));
        return id.toString();
    }
    JsonNode criar(String c) throws Exception {
        return json.readTree(mvc.perform(post("/api/clientes/"+c+"/chat/conversas").header("X-Perfil",c))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }
    String url(String c,String conversa) { return "/api/clientes/"+c+"/chat/conversas/"+conversa+"/mensagens"; }
    @Test void persisteConversaFeedbackEReenvioIdempotente() throws Exception {
        var c=cliente(); var conversa=criar(c).get("id").asString(); var chave=UUID.randomUUID();
        when(ollama.gerar(anyString())).thenReturn(new OllamaClient.Geracao(new OllamaClient.Plano("DUVIDA",List.of(),List.of("RAM_SSD")),"llama3.2:3b",42,"{\"intencao\":\"DUVIDA\",\"produtos\":[],\"conteudos\":[\"RAM_SSD\"]}"));
        var payload=json.writeValueAsString(Map.of("chaveOperacao",chave,"texto","Qual a diferença entre RAM e SSD?"));
        var data=json.readTree(mvc.perform(post(url(c,conversa)).header("X-Perfil",c).contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk()).andExpect(jsonPath("$.processando").value(false)).andReturn().getResponse().getContentAsString());
        assertThat(data.get("mensagens").size()).isEqualTo(2);
        var resposta=data.get("mensagens").get(1).get("id").asString();
        for(boolean util:List.of(true,false)) mvc.perform(put("/api/clientes/"+c+"/chat/mensagens/"+resposta+"/feedback").header("X-Perfil",c)
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("util",util))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.util").value(util));
        assertThat(jdbc.queryForObject("select count(*) from chat_feedbacks where mensagem_id=?::uuid",Integer.class,resposta)).isEqualTo(1);
        mvc.perform(post(url(c,conversa)).header("X-Perfil",c).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isOk());
        verify(ollama,times(1)).gerar(anyString());
        mvc.perform(get("/api/clientes/"+c+"/chat/conversas/"+conversa).header("X-Perfil",c))
            .andExpect(status().isOk()).andExpect(jsonPath("$.mensagens[1].feedback.util").value(false));
    }
    @Test void isolaPerfilEValidaPreferencias() throws Exception {
        var c=cliente(); var conversa=criar(c).get("id").asString(); var outro=UUID.randomUUID().toString();
        mvc.perform(get("/api/clientes/"+c+"/chat/conversas/"+conversa).header("X-Perfil",outro)).andExpect(status().isForbidden());
        mvc.perform(get("/api/clientes/"+c+"/chat/conversas").header("X-Perfil","ADMIN")).andExpect(status().isForbidden());
        mvc.perform(put("/api/clientes/"+c+"/chat/preferencias").header("X-Perfil",c).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("finalidade","JOGOS","orcamento",2500,"categorias",List.of(),"componentes","AM5"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.orcamento").value(2500));
        mvc.perform(put("/api/clientes/"+c+"/chat/preferencias").header("X-Perfil",c).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("finalidade","JOGOS","orcamento",-1,"categorias",List.of())))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/chat/dataset").header("X-Perfil",c)).andExpect(status().isForbidden());
    }
    @Test void avaliaContextoAbsurdoNaIaSemForcarCompraPorPalavraChave() throws Exception {
        var c=cliente();var conversa=criar(c).get("id").asString();
        when(ollama.gerar(anyString())).thenReturn(new OllamaClient.Geracao(new OllamaClient.Plano("FORA_ESCOPO",List.of(),List.of()),"modelo-ajustado",8,"{\"intencao\":\"FORA_ESCOPO\",\"produtos\":[],\"conteudos\":[]}"));
        mvc.perform(post(url(c,conversa)).header("X-Perfil",c).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("chaveOperacao",UUID.randomUUID(),"texto","Me recomende peças de computador para lavar minhas calças."))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.mensagens[1].produtos").isEmpty())
            .andExpect(jsonPath("$.mensagens[1].modelo").value("modelo-ajustado"));
        verify(ollama).gerar(argThat(contexto->contexto.contains("lavar minhas calças")&&!contexto.contains("\"modo\"")));
    }
    @Test void naoBloqueiaPalavraDeOutroAssuntoQuandoOContextoETecnico() throws Exception {
        var c=cliente();var conversa=criar(c).get("id").asString();
        when(ollama.gerar(anyString())).thenReturn(new OllamaClient.Geracao(new OllamaClient.Plano("DUVIDA",List.of(),List.of("JOGOS")),"modelo-ajustado",8,"{\"intencao\":\"DUVIDA\",\"produtos\":[],\"conteudos\":[\"JOGOS\"]}"));
        mvc.perform(post(url(c,conversa)).header("X-Perfil",c).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("chaveOperacao",UUID.randomUUID(),"texto","O que informar para escolher um computador para jogos de futebol?"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.mensagens[1].modelo").value("modelo-ajustado"));
        verify(ollama).gerar(anyString());
    }
    @Test void registraFalhaSemRespostaMockadaENaoAceitaProdutoInventado() throws Exception {
        var c=cliente(); var conversa=criar(c).get("id").asString();
        when(ollama.gerar(anyString())).thenThrow(new RegraException(HttpStatus.SERVICE_UNAVAILABLE,"Ollama indisponível"));
        mvc.perform(post(url(c,conversa)).header("X-Perfil",c).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("chaveOperacao",UUID.randomUUID(),"texto","Preciso de uma GPU")))).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/clientes/"+c+"/chat/conversas/"+conversa).header("X-Perfil",c))
            .andExpect(jsonPath("$.processando").value(false)).andExpect(jsonPath("$.mensagens[0].estado").value("ERRO"));
        doReturn(new OllamaClient.Geracao(new OllamaClient.Plano("RECOMENDAR",List.of("INVENTADO"),List.of()),"teste",1,"{}")).when(ollama).gerar(anyString());
        mvc.perform(post(url(c,conversa)).header("X-Perfil",c).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("chaveOperacao",UUID.randomUUID(),"texto","Preciso de uma GPU")))).andExpect(status().isBadGateway());
        assertThat(jdbc.queryForObject("select count(*) from chat_mensagens where conversa_id=?::uuid and papel='ASSISTENTE'",Integer.class,conversa)).isZero();
    }
    @Test void registraPreparacaoSemConfundirComTreinamentoERejeitaPesosIguais() throws Exception {
        var versao="teste-"+UUID.randomUUID();
        var preparacao=Map.of("versao",versao,"modeloBase","llama3.2:3b","datasetSha256","a".repeat(64),
            "exemplosVendas",2,"exemplosFeedback",1,"configuracao",Map.of("metodo","QLoRA"));
        mvc.perform(post("/api/admin/chat/treinamentos").header("X-Perfil","ADMIN").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(preparacao))).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PREPARADO"));
        var divergente=new HashMap<String,Object>(preparacao); divergente.put("datasetSha256","b".repeat(64));
        mvc.perform(post("/api/admin/chat/treinamentos").header("X-Perfil","ADMIN").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(divergente))).andExpect(status().isConflict());
        var falso=Map.of("modeloResultado","modelo-teste","artefatoSha256","c".repeat(64),"passos",1,
            "adaptadorAntes","d".repeat(64),"adaptadorDepois","d".repeat(64),"metricas",Map.of());
        mvc.perform(put("/api/admin/chat/treinamentos/"+versao+"/resultado").header("X-Perfil","ADMIN").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(falso))).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select estado from chat_treinamentos where versao=?",String.class,versao)).isEqualTo("PREPARADO");
    }
}
