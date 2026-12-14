package com.lucas.ecomm.chat.service;

import com.lucas.ecomm.chat.repository.ContextoChatRepository;
import com.lucas.ecomm.shared.api.RegraException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service @Transactional(readOnly=true)
public class ChatDatasetService {
    private final ContextoChatRepository contexto;
    private final NamedParameterJdbcTemplate jdbc;
    public ChatDatasetService(ContextoChatRepository contexto,NamedParameterJdbcTemplate jdbc) { this.contexto=contexto; this.jdbc=jdbc; }
    public Map<String,Object> exportar(String perfil) {
        if(!"ADMIN".equals(perfil)) throw new RegraException(HttpStatus.FORBIDDEN,"A preparação de treinamento está disponível somente para o administrador.");
        var vendas=contexto.vendasParaTreino().stream().map(v->{
            var item=new LinkedHashMap<String,Object>();
            item.put("id",v.get("item_id").toString());
            item.put("cliente","cliente-"+UUID.nameUUIDFromBytes(v.get("cliente_id").toString().getBytes(StandardCharsets.UTF_8)));
            for(String campo:List.of("nome_produto","quantidade","preco_unitario","categorias")) item.put(campo,v.get(campo));
            item.put("data",v.get("criado_em").toString()); return item;
        }).toList();
        var feedbacks=jdbc.queryForList("""
            SELECT f.id::text id,f.util,f.comentario,f.revisado,f.correcao,q.contexto,m.plano_modelo plano,m.modelo,
              m.conversa_id::text conversa
            FROM chat_feedbacks f JOIN chat_mensagens m ON m.id=f.mensagem_id
            JOIN chat_mensagens q ON q.id=m.resposta_a
            WHERE m.estado='OK' AND m.plano_modelo IS NOT NULL AND m.modelo <> 'POLITICA_LOCAL'
            ORDER BY f.criado_em LIMIT 1000
            """,Map.of());
        return Map.of("requisito","RNF0044 (IA)","sistema",OllamaClient.SISTEMA,"catalogo",contexto.catalogo(),
            "conhecimentos",ConhecimentoHardware.CONTEUDOS,"vendas",vendas,"feedbacks",feedbacks,
            "criterio","Vendas ENTREGUE; feedback positivo sujeito a revisão e negativos apenas com correção. Remover dados pessoais de mensagens antes do treino.");
    }
}
