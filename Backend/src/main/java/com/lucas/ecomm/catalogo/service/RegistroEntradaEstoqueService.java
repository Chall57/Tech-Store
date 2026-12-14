package com.lucas.ecomm.catalogo.service;

import com.lucas.ecomm.catalogo.model.*;
import com.lucas.ecomm.catalogo.repository.*;
import com.lucas.ecomm.shared.api.RegraException;
import com.lucas.ecomm.shared.service.AuditoriaService;
import java.math.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class RegistroEntradaEstoqueService {
    private final EntradaEstoqueRepository entradas;
    private final FornecedorRepository fornecedores;
    private final EstoqueRepository estoques;
    private final MovimentacaoEstoqueService movimentacoes;
    private final AuditoriaService auditoria;
    public RegistroEntradaEstoqueService(EntradaEstoqueRepository entradas,FornecedorRepository fornecedores,EstoqueRepository estoques,
        MovimentacaoEstoqueService movimentacoes,AuditoriaService auditoria) {
        this.entradas=entradas; this.fornecedores=fornecedores; this.estoques=estoques; this.movimentacoes=movimentacoes; this.auditoria=auditoria;
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public EntradaEstoqueModel registrar(ProdutoModel p,EstoqueModel saldo,UUID fornecedorId,int quantidade,BigDecimal custo,LocalDate data) {
        if(quantidade<=0||custo.signum()<=0||data.isAfter(LocalDate.now())) throw RegraException.invalido("Informe quantidade e custo positivos e uma data de entrada válida.");
        var fornecedor=fornecedores.findById(fornecedorId).orElseThrow(()->RegraException.inexistente("Fornecedor não encontrado."));
        var entrada=new EntradaEstoqueModel(); entrada.setProduto(p); entrada.setFornecedor(fornecedor);
        entrada.setQuantidade(quantidade); entrada.setCustoUnitario(custo); entrada.setDataEntrada(data); entradas.saveAndFlush(entrada);
        movimentacoes.preparar(MovimentacaoEstoqueService.Tipo.ENTRADA,entrada.getId(),entrada.getId(),fornecedorId);
        var maior=entradas.maiorCusto(p.getId()).max(p.getCusto());
        p.setCusto(maior); p.setPreco(maior.multiply(BigDecimal.ONE.add(p.getGrupoPrecificacao().getMargemMinima().movePointLeft(2))).setScale(2,RoundingMode.CEILING));
        saldo.setQuantidade(Math.addExact(saldo.getQuantidade(),quantidade)); estoques.flush();
        movimentacoes.limpar();
        auditoria.registrar("CADASTRAR","EntradaEstoque:"+entrada.getId(),null,Map.of(
            "produtoId",p.getId(),"fornecedorId",fornecedorId,"quantidade",quantidade,"custoUnitario",custo,"dataEntrada",data,"precoCalculado",p.getPreco()));
        return entrada;
    }
}
