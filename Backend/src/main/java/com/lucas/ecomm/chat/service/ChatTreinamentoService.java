package com.lucas.ecomm.chat.service;

import com.lucas.ecomm.chat.dto.TreinamentoChatDto.*;
import com.lucas.ecomm.chat.repository.FeedbackRepository;
import com.lucas.ecomm.shared.api.RegraException;
import com.lucas.ecomm.shared.service.AuditoriaService;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service @Transactional
public class ChatTreinamentoService {
    private final NamedParameterJdbcTemplate jdbc;
    private final FeedbackRepository feedbacks;
    private final JsonMapper json;
    private final AuditoriaService auditoria;
    public ChatTreinamentoService(NamedParameterJdbcTemplate jdbc,FeedbackRepository feedbacks,JsonMapper json,AuditoriaService auditoria) {
        this.jdbc=jdbc;this.feedbacks=feedbacks;this.json=json;this.auditoria=auditoria;
    }
    private void admin(String perfil) { if(!"ADMIN".equals(perfil)) throw new RegraException(HttpStatus.FORBIDDEN,"Operação disponível somente para o administrador."); }
    public void revisar(String perfil,UUID id,Curadoria r) {
        admin(perfil);
        var f=feedbacks.findById(id).orElseThrow(()->RegraException.inexistente("Avaliação não encontrada."));
        if(f.getUtil()!=r.util()) throw RegraException.conflito("A avaliação mudou; consulte-a novamente antes de revisar.");
        if(!r.util() && (r.correcao()==null||r.correcao().isBlank())) throw RegraException.invalido("Feedback negativo exige uma resposta corrigida para treinamento.");
        if(r.correcao()!=null && !r.correcao().isBlank()) {
            try {
                var plano=json.readValue(r.correcao(),OllamaClient.Plano.class);
                var pergunta=f.getMensagem().getRespostaA();
                var contexto=json.readTree(pergunta.getContexto());var codigos=new HashSet<String>();
                for(var item:contexto.path("catalogo")) codigos.add(item.path("codigo").asString());
                ChatService.validarPlano(plano,codigos);
            } catch(RegraException e) { throw e; }
            catch(RuntimeException e) { throw RegraException.invalido("A correção deve conter um plano JSON válido."); }
        }
        f.setRevisado(true); f.setCorrecao(r.correcao()); feedbacks.saveAndFlush(f);
        auditoria.registrar("REVISAR_FEEDBACK","ChatFeedback:"+id,null,Map.of("util",r.util()));
    }
    public Map<String,Object> preparar(String perfil,Preparacao r) {
        admin(perfil);
        var existentes=jdbc.queryForList("SELECT * FROM chat_treinamentos WHERE versao=:v",Map.of("v",r.versao()));
        if(!existentes.isEmpty()) {
            if(!r.datasetSha256().equals(existentes.getFirst().get("dataset_sha256"))) throw RegraException.conflito("A versão já está vinculada a outro conjunto de dados.");
            return existentes.getFirst();
        }
        jdbc.update("""
            INSERT INTO chat_treinamentos(versao,modelo_base,estado,dataset_sha256,exemplos_vendas,exemplos_feedback,configuracao)
            VALUES(:v,:base,'PREPARADO',:hash,:vendas,:feedback,:config)
            """,Map.of("v",r.versao(),"base",r.modeloBase(),"hash",r.datasetSha256(),"vendas",r.exemplosVendas(),"feedback",r.exemplosFeedback(),"config",json.writeValueAsString(r.configuracao())));
        auditoria.registrar("PREPARAR_TREINAMENTO","ChatModelo:"+r.versao(),null,Map.of("datasetSha256",r.datasetSha256()));
        return exigir(r.versao());
    }
    public Map<String,Object> registrarResultado(String perfil,String versao,Resultado r) {
        admin(perfil); var atual=exigir(versao);
        if(r.adaptadorAntes().equals(r.adaptadorDepois())) throw RegraException.invalido("Não há evidência de atualização dos pesos do adaptador.");
        if(!atual.get("estado").equals("PREPARADO")) throw RegraException.conflito("Esta versão já recebeu um resultado; prepare uma nova versão para outro treinamento.");
        var metricas=new LinkedHashMap<>(r.metricas()); metricas.put("passos",r.passos());metricas.put("adaptadorAntes",r.adaptadorAntes());metricas.put("adaptadorDepois",r.adaptadorDepois());
        jdbc.update("UPDATE chat_treinamentos SET estado='TREINADO',modelo_resultado=:modelo,artefato_sha256=:hash,metricas=:metricas WHERE versao=:v",
            Map.of("modelo",r.modeloResultado(),"hash",r.artefatoSha256(),"metricas",json.writeValueAsString(metricas),"v",versao));
        auditoria.registrar("REGISTRAR_TREINAMENTO","ChatModelo:"+versao,null,Map.of("passos",r.passos(),"artefatoSha256",r.artefatoSha256()));
        return exigir(versao);
    }
    private Map<String,Object> exigir(String versao) {
        return jdbc.queryForList("SELECT * FROM chat_treinamentos WHERE versao=:v",Map.of("v",versao)).stream().findFirst()
            .orElseThrow(()->RegraException.inexistente("Versão de treinamento não encontrada."));
    }
    @Transactional(readOnly=true) public List<Map<String,Object>> listar(String perfil) { admin(perfil);return jdbc.queryForList("SELECT * FROM chat_treinamentos ORDER BY criado_em DESC LIMIT 30",Map.of()); }
}
