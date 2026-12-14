package com.lucas.ecomm.catalogo.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

@Entity @Immutable @Table(name="movimentacoes_estoque")
public class MovimentacaoEstoqueModel {
    @Id private UUID id;
    private long sequencia;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="estoque_id") private EstoqueModel estoque;
    private String tipo;
    private int quantidade;
    private int saldoAnterior;
    private int saldoAtual;
    private UUID referenciaId;
    private UUID entradaId;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="fornecedor_id") private FornecedorModel fornecedor;
    private BigDecimal custoUnitario;
    private String responsavel;
    private String observacao;
    private Instant registradoEm;
    public UUID getId() { return id; }
    public long getSequencia() { return sequencia; }
    public EstoqueModel getEstoque() { return estoque; }
    public String getTipo() { return tipo; }
    public int getQuantidade() { return quantidade; }
    public int getSaldoAnterior() { return saldoAnterior; }
    public int getSaldoAtual() { return saldoAtual; }
    public UUID getReferenciaId() { return referenciaId; }
    public UUID getEntradaId() { return entradaId; }
    public FornecedorModel getFornecedor() { return fornecedor; }
    public BigDecimal getCustoUnitario() { return custoUnitario; }
    public String getResponsavel() { return responsavel; }
    public String getObservacao() { return observacao; }
    public Instant getRegistradoEm() { return registradoEm; }
}
