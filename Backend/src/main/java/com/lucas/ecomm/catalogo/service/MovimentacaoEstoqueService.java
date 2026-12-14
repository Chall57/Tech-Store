package com.lucas.ecomm.catalogo.service;

import com.lucas.ecomm.catalogo.repository.MovimentacaoEstoqueRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class MovimentacaoEstoqueService {
    public enum Tipo { CADASTRO, ENTRADA, VENDA, REENTRADA }
    private final EntityManager em;
    private final MovimentacaoEstoqueRepository repository;
    public MovimentacaoEstoqueService(EntityManager em,MovimentacaoEstoqueRepository repository) { this.em=em; this.repository=repository; }

    public record Resposta(UUID id,long sequencia,UUID produtoId,String produto,String tipo,int quantidade,
        int saldoAnterior,int saldoAtual,UUID referenciaId,UUID entradaId,String fornecedor,
        BigDecimal custoUnitario,String responsavel,String observacao,Instant registradoEm) {}

    @Transactional(readOnly=true)
    public List<Resposta> listar(UUID produtoId) {
        return repository.consultar(produtoId,PageRequest.of(0,200)).stream().map(m->new Resposta(
            m.getId(),m.getSequencia(),m.getEstoque().getProduto().getId(),m.getEstoque().getProduto().getNome(),m.getTipo(),
            m.getQuantidade(),m.getSaldoAnterior(),m.getSaldoAtual(),m.getReferenciaId(),m.getEntradaId(),
            m.getFornecedor()==null?null:m.getFornecedor().getNome(),m.getCustoUnitario(),m.getResponsavel(),m.getObservacao(),m.getRegistradoEm())).toList();
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public void preparar(Tipo tipo,UUID referencia,UUID entrada,UUID fornecedor) {
        // RNF0012 — Vincula a origem à transação.
        em.flush();
        var atributos=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        String responsavel=atributos instanceof org.springframework.web.context.request.ServletRequestAttributes r
            ? r.getRequest().getHeader("X-Perfil") : "SISTEMA";
        em.createNativeQuery("""
            select set_config('techstore.estoque.tipo',:tipo,true),
                   set_config('techstore.estoque.referencia',:referencia,true),
                   set_config('techstore.estoque.entrada',:entrada,true),
                   set_config('techstore.estoque.fornecedor',:fornecedor,true),
                   set_config('techstore.estoque.responsavel',:responsavel,true)
            """).setParameter("tipo",tipo.name()).setParameter("referencia",referencia==null?"":referencia.toString())
            .setParameter("entrada",entrada==null?"":entrada.toString()).setParameter("fornecedor",fornecedor==null?"":fornecedor.toString())
            .setParameter("responsavel",responsavel==null?"LOCAL":responsavel).getSingleResult();
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void limpar() {
        em.flush();
        em.createNativeQuery("""
            select set_config('techstore.estoque.tipo','',true),set_config('techstore.estoque.referencia','',true),
                set_config('techstore.estoque.entrada','',true),set_config('techstore.estoque.fornecedor','',true),
                set_config('techstore.estoque.responsavel','',true)
            """).getSingleResult();
    }
}
