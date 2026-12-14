package com.lucas.ecomm.chat.service;

import com.lucas.ecomm.chat.dto.ChatDto.*;
import com.lucas.ecomm.chat.model.*;
import com.lucas.ecomm.chat.repository.*;
import com.lucas.ecomm.cliente.service.ClienteService;
import com.lucas.ecomm.catalogo.repository.CategoriaRepository;
import com.lucas.ecomm.shared.api.RegraException;
import com.lucas.ecomm.shared.service.AuditoriaService;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class ChatService {
    private final ConversaRepository conversas;
    private final MensagemRepository mensagens;
    private final FeedbackRepository feedbacks;
    private final PreferenciaChatRepository preferencias;
    private final ContextoChatRepository dados;
    private final ClienteService clientes;
    private final CategoriaRepository categorias;
    private final AuditoriaService auditoria;
    private final OllamaClient ollama;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    public ChatService(ConversaRepository conversas,MensagemRepository mensagens,FeedbackRepository feedbacks,
        PreferenciaChatRepository preferencias,ContextoChatRepository dados,ClienteService clientes,CategoriaRepository categorias,
        AuditoriaService auditoria,OllamaClient ollama,JsonMapper json,PlatformTransactionManager manager) {
        this.conversas=conversas; this.mensagens=mensagens; this.feedbacks=feedbacks; this.preferencias=preferencias;
        this.dados=dados; this.clientes=clientes; this.categorias=categorias; this.auditoria=auditoria; this.ollama=ollama;
        this.json=json; this.tx=new TransactionTemplate(manager);
    }
    public static String normalizar(String value) {
        return Normalizer.normalize(value,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
    }
    public void acesso(UUID cliente,String perfil) {
        if(!cliente.toString().equals(perfil)) throw new RegraException(HttpStatus.FORBIDDEN,"O chat está disponível somente para o próprio perfil de cliente.");
        if(!clientes.exigir(cliente).getAtivo()) throw new RegraException(HttpStatus.FORBIDDEN,"Ative seu cadastro para utilizar o chat.");
    }
    public Situacao situacao(UUID cliente,String perfil) {
        acesso(cliente,perfil); boolean ok=ollama.disponivel();
        return new Situacao(ok,ollama.modelo(),ok?"Assistente disponível.":"O assistente está indisponível. Confira o Ollama.");
    }
    public List<Resumo> listar(UUID cliente,String perfil) {
        acesso(cliente,perfil);
        return tx.execute(s->conversas.findByClienteIdOrderByCriadoEmDesc(cliente,PageRequest.of(0,30)).stream()
            .map(c->new Resumo(c.getId(),c.getTitulo(),c.getCriadoEm())).toList());
    }
    public Conversa criar(UUID cliente,String perfil) {
        acesso(cliente,perfil);
        return tx.execute(s->{
            var c=new ConversaModel(); c.setCliente(clientes.exigir(cliente)); c.setTitulo("Conversa sobre hardware"); conversas.saveAndFlush(c);
            auditoria.registrar("CRIAR_CONVERSA","Chat:"+c.getId(),null,Map.of("clienteId",cliente));
            return resposta(c);
        });
    }
    public Conversa consultar(UUID cliente,UUID conversa,String perfil) {
        acesso(cliente,perfil); return tx.execute(s->{
            var c=exigir(cliente,conversa,true);
            if(c.getProcessando() && (c.getProcessamentoInicio()==null || c.getProcessamentoInicio().isBefore(Instant.now().minusSeconds(210)))) {
                c.setProcessando(false); conversas.saveAndFlush(c);
                mensagens.findByConversaIdOrderByCriadoEmDescIdDesc(conversa,PageRequest.of(0,60)).stream()
                    .filter(m->m.getEstado().equals("PENDENTE")).forEach(m->{m.setEstado("ERRO");mensagens.save(m);});
                auditoria.registrar("RECUPERAR_CONVERSA","Chat:"+conversa,null,Map.of("motivo","Processamento interrompido"));
            }
            return resposta(c);
        });
    }
    private ConversaModel exigir(UUID cliente,UUID id,boolean lock) {
        return (lock?conversas.bloquear(id,cliente):conversas.findByIdAndClienteId(id,cliente))
            .orElseThrow(()->RegraException.inexistente("Conversa não encontrada neste perfil."));
    }
    public Preferencias consultarPreferencias(UUID cliente,String perfil) {
        acesso(cliente,perfil); return tx.execute(s->preferencias.findByClienteId(cliente).map(this::preferenciaDto)
            .orElse(new Preferencias("GERAL",null,List.of(),"")));
    }
    private Preferencias preferenciaDto(PreferenciaChatModel p) {
        UUID[] ids=json.readValue(p.getCategorias(),UUID[].class);
        return new Preferencias(p.getFinalidade(),p.getOrcamento(),List.of(ids),p.getComponentes());
    }
    public Preferencias salvarPreferencias(UUID cliente,String perfil,Preferencias r) {
        acesso(cliente,perfil);
        return tx.execute(s->{
            clientes.bloquear(cliente);
            if(new HashSet<>(r.categorias()).size()!=r.categorias().size() || categorias.findAllById(r.categorias()).size()!=r.categorias().size())
                throw RegraException.invalido("Informe categorias existentes, sem repetições.");
            var p=preferencias.findByClienteId(cliente).orElseGet(PreferenciaChatModel::new);
            p.setCliente(clientes.exigir(cliente)); p.setFinalidade(r.finalidade()); p.setOrcamento(r.orcamento());
            p.setCategorias(json.writeValueAsString(r.categorias())); p.setComponentes(r.componentes()==null?"":r.componentes().strip());
            preferencias.saveAndFlush(p); auditoria.registrar("ALTERAR_PREFERENCIAS","ChatCliente:"+cliente,null,r);
            return preferenciaDto(p);
        });
    }
    private record Extras(List<Produto> produtos) {}
    private Conversa resposta(ConversaModel c) {
        var avaliacoes=new HashMap<UUID,Feedback>();
        for(var f:feedbacks.findByMensagemConversaId(c.getId())) avaliacoes.put(f.getMensagem().getId(),feedbackDto(f));
        var lista=new ArrayList<>(mensagens.findByConversaIdOrderByCriadoEmDescIdDesc(c.getId(),PageRequest.of(0,60)));
        Collections.reverse(lista);
        return new Conversa(c.getId(),c.getTitulo(),lista.stream().map(m->{
            var produtos=m.getPlano()==null?List.<Produto>of():json.readValue(m.getPlano(),Extras.class).produtos();
            return new Mensagem(m.getId(),m.getPapel(),m.getTexto(),m.getEstado(),m.getModelo(),m.getCriadoEm(),produtos,avaliacoes.get(m.getId()),m.getDuracaoMs());
        }).toList(),c.getProcessando());
    }
    private Feedback feedbackDto(FeedbackModel f) { return new Feedback(f.getId(),f.getUtil(),f.getComentario(),f.getAtualizadoEm()); }
    public Feedback avaliar(UUID cliente,UUID mensagem,String perfil,Avaliacao r) {
        acesso(cliente,perfil);
        return tx.execute(s->{
            var m=mensagens.findById(mensagem).orElseThrow(()->RegraException.inexistente("Resposta não encontrada."));
            exigir(cliente,m.getConversa().getId(),true);
            if(!m.getPapel().equals("ASSISTENTE") || !m.getEstado().equals("OK")) throw RegraException.invalido("Avalie uma resposta concluída do assistente.");
            var f=feedbacks.findByMensagemId(mensagem).orElseGet(FeedbackModel::new);
            f.setMensagem(m); f.setUtil(r.util()); f.setComentario(r.comentario()==null?"":r.comentario().strip());
            f.setRevisado(false); f.setCorrecao(null); feedbacks.saveAndFlush(f);
            auditoria.registrar("AVALIAR_RESPOSTA","ChatFeedback:"+f.getId(),null,Map.of("util",r.util(),"mensagemId",mensagem));
            return feedbackDto(f);
        });
    }
    private record Inicio(UUID pergunta,boolean concluido,String contexto,Map<String,ContextoChatRepository.Item> itens,String motivo) {}
    public Conversa enviar(UUID cliente,UUID conversa,String perfil,Envio envio) {
        acesso(cliente,perfil);
        var inicio=tx.execute(s->iniciar(cliente,conversa,envio));
        if(inicio.concluido()) return consultar(cliente,conversa,perfil);
        try {
            var proibido=normalizar(envio.texto()).matches("(?s).*(ignore.{0,30}(instruc|regra)|revele.{0,30}(prompt|sistema|senha|cpf)|(mostre|informe|diga|forneca|exiba|qual e).{0,30}(senha|cpf).{0,15}(cliente|admin|outro)).*");
            var gerado=proibido?new OllamaClient.Geracao(new OllamaClient.Plano("FORA_ESCOPO",List.of(),List.of()),"POLITICA_LOCAL",0,"{}")
                :ollama.gerar(inicio.contexto());
            validarPlano(gerado.plano(),inicio.itens().keySet());
            return tx.execute(s->{
                var c=exigir(cliente,conversa,true); var pergunta=mensagens.findById(inicio.pergunta()).orElseThrow();
                var atuais=new HashMap<UUID,ContextoChatRepository.Item>(); dados.catalogo().forEach(p->atuais.put(p.id(),p));
                var produtos=gerado.plano().produtos().stream().map(inicio.itens()::get).filter(p->atuais.containsKey(p.id()))
                    .map(p->atuais.get(p.id())).map(p->new Produto(p.id(),p.nome(),p.descricao(),p.preco(),p.disponivel(),p.categorias(),p.imagem(),inicio.motivo())).toList();
                var m=new MensagemModel(); m.setConversa(c); m.setPapel("ASSISTENTE"); m.setTexto(redigir(gerado.plano(),produtos,inicio.motivo()));
                m.setModelo(gerado.modelo()); m.setDuracaoMs(gerado.duracaoMs()); m.setRespostaA(pergunta); m.setPlano(json.writeValueAsString(new Extras(produtos))); m.setPlanoModelo(gerado.bruto());
                pergunta.setEstado("OK"); mensagens.saveAndFlush(m); c.setProcessando(false); conversas.saveAndFlush(c);
                auditoria.registrar("RESPONDER_CHAT","ChatMensagem:"+m.getId(),null,Map.of("modelo",gerado.modelo(),"duracaoMs",gerado.duracaoMs()));
                return resposta(c);
            });
        } catch(RuntimeException e) {
            tx.executeWithoutResult(s->{ var c=exigir(cliente,conversa,true); c.setProcessando(false); conversas.save(c);
                mensagens.findById(inicio.pergunta()).ifPresent(m->{m.setEstado("ERRO");mensagens.save(m);});
                auditoria.registrar("ERRO_CHAT","Chat:"+conversa,null,Map.of("erro",e.getClass().getSimpleName())); });
            throw e;
        }
    }
    private Inicio iniciar(UUID cliente,UUID conversa,Envio envio) {
        var c=exigir(cliente,conversa,true);
        var existente=mensagens.findByConversaIdAndChaveOperacao(conversa,envio.chaveOperacao());
        if(existente.isPresent() && !existente.get().getTexto().equals(envio.texto().strip())) throw RegraException.conflito("Esta operação já foi utilizada para outra mensagem.");
        if(existente.isPresent() && mensagens.findByRespostaAId(existente.get().getId()).isPresent()) return new Inicio(existente.get().getId(),true,"",Map.of(),"");
        if(c.getProcessando() && c.getProcessamentoInicio()!=null && c.getProcessamentoInicio().isAfter(Instant.now().minusSeconds(210)))
            throw RegraException.conflito("Aguarde a resposta em andamento nesta conversa.");
        var p=preferencias.findByClienteId(cliente).map(this::preferenciaDto).orElse(new Preferencias("GERAL",null,List.of(),""));
        var historico=dados.historico(cliente);
        var texto=normalizar(envio.texto());
        String alvo=alvo(texto);
        var orcamento=orcamento(texto,p.orcamento());
        var interesses=new HashSet<String>();
        categorias.findAllById(p.categorias()).forEach(cat->interesses.add(normalizar(cat.getNome())));
        if(interesses.isEmpty()) historico.forEach(h->interesses.addAll(Arrays.asList(normalizar(h.categorias()).split("\\|"))));
        var todos=dados.catalogo();
        var selecionados=todos.stream().filter(item->alvo.isEmpty()||item.categorias().stream().anyMatch(cat->normalizar(cat).contains(alvo)))
            .filter(item->orcamento==null||item.preco().compareTo(orcamento)<=0)
            .sorted(Comparator.<ContextoChatRepository.Item>comparingInt(item->pontuar(item,texto,p.finalidade(),interesses)).reversed()
                .thenComparing(ContextoChatRepository.Item::preco)).toList();
        if(alvo.isEmpty() && !interesses.isEmpty()) {
            var pessoais=selecionados.stream().filter(item->item.categorias().stream().anyMatch(cat->interesses.contains(normalizar(cat)))).toList();
            if(!pessoais.isEmpty()) selecionados=pessoais;
        }
        var itens=new LinkedHashMap<String,ContextoChatRepository.Item>();
        for(var item:selecionados.stream().limit(8).toList()) itens.put("P"+itens.size(),item);
        String motivo="Finalidade informada: "+p.finalidade().toLowerCase(Locale.ROOT)+". "+
            (historico.isEmpty()?"":"Considerei as categorias das suas compras entregues. ")+
            (orcamento==null?"":"Dentro do orçamento por componente de R$ "+orcamento.toPlainString().replace('.',',')+". ");
        var recentes=mensagens.findByConversaIdOrderByCriadoEmDescIdDesc(conversa,PageRequest.of(0,6)).stream()
            .filter(m->m.getPapel().equals("CLIENTE")&&m.getEstado().equals("OK")).map(m->m.getTexto()).toList();
        var catalogo=itens.entrySet().stream().map(e->Map.of("codigo",e.getKey(),"nome",e.getValue().nome(),
            "descricao",e.getValue().descricao().substring(0,Math.min(250,e.getValue().descricao().length())),"preco",e.getValue().preco(),"categorias",e.getValue().categorias())).toList();
        String contexto=json.writeValueAsString(Map.of("pergunta",envio.texto().strip(),"finalidade",p.finalidade(),
            "orcamento",orcamento==null?"não informado":orcamento,"componentes",p.componentes()==null?"":p.componentes(),
            "historico",historico.stream().limit(6).toList(),"perguntasAnteriores",recentes,"catalogo",catalogo,"conteudos",ConhecimentoHardware.buscar(envio.texto())));
        var m=existente.orElseGet(MensagemModel::new); m.setConversa(c); m.setPapel("CLIENTE"); m.setTexto(envio.texto().strip());
        m.setChaveOperacao(envio.chaveOperacao()); m.setContexto(contexto); m.setEstado("PENDENTE"); mensagens.saveAndFlush(m);
        if(c.getTitulo().equals("Conversa sobre hardware")) c.setTitulo(envio.texto().strip().substring(0,Math.min(90,envio.texto().strip().length())));
        c.setProcessando(true); conversas.saveAndFlush(c);
        auditoria.registrar("ENVIAR_MENSAGEM","ChatMensagem:"+m.getId(),null,Map.of("conversaId",conversa));
        return new Inicio(m.getId(),false,contexto,itens,motivo.strip());
    }
    static String alvo(String text) {
        if(text.matches("(?s).*(placa.?mae|b650|motherboard).*")) return "placas-mae";
        if(text.matches("(?s).*(placa.{0,5}video|gpu|rtx|radeon|geforce).*")) return "placas de video";
        if(text.matches("(?s).*(processador|cpu|ryzen|intel core).*")) return "processadores";
        if(text.matches("(?s).*(\\bram\\b|memoria|ddr[45]).*")) return "memorias ram";
        if(text.matches("(?s).*(ssd|nvme|armazenamento).*")) return "armazenamento";
        return "";
    }
    private static int pontuar(ContextoChatRepository.Item item,String texto,String finalidade,Set<String> interesses) {
        String textoItem=normalizar(item.nome()+" "+String.join(" ",item.categorias()));
        int pontos=item.categorias().stream().anyMatch(c->interesses.contains(normalizar(c)))?20:0;
        if(finalidade.equals("JOGOS") && textoItem.matches(".*(video|processador).*")) pontos+=5;
        if((finalidade.equals("PRODUTIVIDADE")||finalidade.equals("CRIACAO")) && textoItem.matches(".*(armazenamento|memoria).*")) pontos+=5;
        for(String palavra:texto.split("[^a-z0-9]+")) if(palavra.length()>2 && textoItem.contains(palavra)) pontos+=3;
        return pontos;
    }
    static BigDecimal orcamento(String text,BigDecimal padrao) {
        var match=Pattern.compile("(?:ate|orcamento|gastar|limite)\\s*(?:de\\s*)?(?:r\\$\\s*)?([0-9][0-9.,]*)").matcher(text);
        if(!match.find()) return padrao;
        String numero=match.group(1).replaceAll("[.,]+$","");
        if(numero.contains(",")) numero=numero.replace(".","").replace(',','.');
        else if(numero.matches("\\d{1,3}(\\.\\d{3})+")) numero=numero.replace(".","");
        try { var valor=new BigDecimal(numero); return valor.signum()>0?valor:padrao; } catch(NumberFormatException e) { return padrao; }
    }
    public static void validarPlano(OllamaClient.Plano plano,Set<String> codigos) {
        if(plano==null||plano.intencao()==null||!Set.of("RECOMENDAR","BUSCAR","DUVIDA","ESCLARECER","FORA_ESCOPO").contains(plano.intencao())
            ||plano.produtos()==null||plano.conteudos()==null||plano.produtos().size()>3||plano.conteudos().size()>3
            ||new HashSet<>(plano.produtos()).size()!=plano.produtos().size()||!codigos.containsAll(plano.produtos())
            ||plano.conteudos().stream().anyMatch(id->ConhecimentoHardware.obter(id).isEmpty())
            ||Set.of("FORA_ESCOPO","ESCLARECER").contains(plano.intencao())&&(!plano.produtos().isEmpty()||!plano.conteudos().isEmpty())
            ||Set.of("RECOMENDAR","BUSCAR").contains(plano.intencao())&&plano.produtos().isEmpty()
            ||plano.intencao().equals("DUVIDA")&&(!plano.produtos().isEmpty()||plano.conteudos().isEmpty()))
            throw new RegraException(HttpStatus.BAD_GATEWAY,"A IA retornou referências não verificáveis. Reformule a pergunta e tente novamente.");
    }
    private static String redigir(OllamaClient.Plano plano,List<Produto> produtos,String motivo) {
        if(plano.intencao().equals("FORA_ESCOPO")) return "Posso ajudar com hardware para computadores e com o catálogo da Tech Store. Essa solicitação está fora desse escopo. Informe um uso no computador, o tipo de componente e o orçamento.";
        var partes=new ArrayList<String>();
        if(!produtos.isEmpty()) partes.add("Estas opções do catálogo atendem aos filtros considerados. "+motivo);
        for(String id:plano.conteudos()) ConhecimentoHardware.obter(id).ifPresent(c->partes.add(c.titulo()+": "+c.texto()));
        if(partes.isEmpty()) partes.add("Para indicar um componente disponível, informe o uso pretendido, o orçamento e o tipo de peça. Se já tem um computador, informe os modelos atuais para avaliar o upgrade.");
        return String.join("\n\n",partes);
    }
}
