package com.lucas.ecomm.catalogo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.lucas.ecomm.support.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("integration") @Transactional
@EnabledIfEnvironmentVariable(named="RUN_DB_TESTS",matches="true")
class EstoqueFisicoIntegrationTests extends IntegracaoPostgres {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    private Map<String,Object> dados() {
        return DadosIntegracao.produto(Map.of("nome","RTX 5060 "+UUID.randomUUID(),"marca","NVIDIA","descricao","Cadastro físico completo",
            "preco",150,"custo",50,"quantidade",10,"ativo",true,
            "grupoPrecificacaoId",jdbc.queryForObject("select id from grupos_precificacao where nome='Padrão'",UUID.class),
            "categorias",List.of(jdbc.queryForObject("select id from categorias where nome='Placas de vídeo'",UUID.class))),jdbc,true);
    }
    private JsonNode cadastrar(Map<String,Object> dados) throws Exception {
        return json.readTree(mvc.perform(post("/api/produtos").header("X-Perfil","ADMIN").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(dados)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }
    @Test void rn0011ValidaMedidasCodigoEConsultaCamposFisicos() throws Exception {
        var dados=dados(); var p=cadastrar(dados); String id=p.get("id").asString();
        assertThat(p.get("alturaCm").decimalValue()).isEqualByComparingTo("5");
        assertThat(p.get("pesoKg").decimalValue()).isEqualByComparingTo("1.2");
        mvc.perform(get("/api/produtos").param("codigoBarras",dados.get("codigoBarras").toString()).param("pesoKg","1.2"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(id));
        dados.remove("estoqueInicial");
        for(String campo:List.of("alturaCm","larguraCm","profundidadeCm","pesoKg","codigoBarras")) {
            var invalido=new LinkedHashMap<>(dados); invalido.put(campo,campo.equals("codigoBarras")?" ":0);
            mvc.perform(put("/api/produtos/"+id).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(invalido)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields."+campo).exists());
        }
        var duplicado=dados(); duplicado.put("codigoBarras",dados.get("codigoBarras"));
        mvc.perform(post("/api/produtos").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(duplicado)))
            .andExpect(status().isConflict());
    }
    @Test void rn0050EstoqueInicialExigeEntradaEEdicaoNaoAlteraSaldo() throws Exception {
        var dados=dados(); var semEntrada=new LinkedHashMap<>(dados); semEntrada.remove("estoqueInicial");
        mvc.perform(post("/api/produtos").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(semEntrada)))
            .andExpect(status().isBadRequest());
        var p=cadastrar(dados); String id=p.get("id").asString();
        var alteracao=new LinkedHashMap<>(semEntrada); alteracao.put("quantidade",11);
        mvc.perform(put("/api/produtos/"+id).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(alteracao)))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/produtos/"+id)).andExpect(jsonPath("$.quantidade").value(10));
        assertThat(jdbc.queryForObject("select count(*) from entradas_estoque where produto_id=?::uuid",Integer.class,id)).isEqualTo(1);
        mvc.perform(get("/api/estoque/movimentacoes").param("produtoId",id)).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].tipo").value("ENTRADA")).andExpect(jsonPath("$[0].fornecedor").isNotEmpty())
            .andExpect(jsonPath("$[0].quantidade").value(10)).andExpect(jsonPath("$[0].entradaId").isNotEmpty());
    }
    @Test void saldoLegadoTemAberturaETrilhaConciliadaSemDuplicacao() {
        assertThat(jdbc.queryForObject("""
            select count(*) from estoques e where e.quantidade <> coalesce(
                (select sum(m.quantidade) from movimentacoes_estoque m where m.estoque_id=e.id),0)
            """,Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
            select count(*) from (select estoque_id,count(*) from movimentacoes_estoque where tipo='ABERTURA_LEGADO'
                group by estoque_id having count(*)>1) duplicados
            """,Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
            select count(*) from movimentacoes_estoque where tipo='ABERTURA_LEGADO'
                and (fornecedor_id is not null or entrada_id is not null or responsavel<>'MIGRACAO_V14')
            """,Integer.class)).isZero();
    }
    @Test void custoDoMovimentoMantemCadaLoteEPrecoUsaOMaiorCusto() throws Exception {
        var p=cadastrar(dados()); String id=p.get("id").asString();
        var fornecedor=jdbc.queryForObject("select fornecedor_id from entradas_estoque where produto_id=?::uuid",UUID.class,id);
        for(int custo:List.of(80,60)) {
            mvc.perform(post("/api/estoque/entradas").header("X-Perfil","ADMIN").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("produtoId",id,"fornecedorId",fornecedor,"quantidade",2,
                    "custoUnitario",custo,"dataEntrada",java.time.LocalDate.now())))).andExpect(status().isCreated());
        }
        var movimentos=json.readTree(mvc.perform(get("/api/estoque/movimentacoes").param("produtoId",id))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(movimentos.get(0).get("custoUnitario").decimalValue()).isEqualByComparingTo("60");
        assertThat(movimentos.get(1).get("custoUnitario").decimalValue()).isEqualByComparingTo("80");
        var atualizado=json.readTree(mvc.perform(get("/api/produtos/"+id)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(atualizado.get("custo").decimalValue()).isEqualByComparingTo("80");
        assertThat(atualizado.get("preco").decimalValue()).isEqualByComparingTo("108");
        assertThat(atualizado.get("quantidade").asInt()).isEqualTo(14);
    }
}
