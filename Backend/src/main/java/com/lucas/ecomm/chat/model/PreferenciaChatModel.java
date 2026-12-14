package com.lucas.ecomm.chat.model;

import com.lucas.ecomm.cliente.model.ClienteModel;
import com.lucas.ecomm.shared.model.BaseModel;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity @Table(name="chat_preferencias")
public class PreferenciaChatModel extends BaseModel {
    @OneToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="cliente_id",unique=true) private ClienteModel cliente;
    @Column(nullable=false,length=30) private String finalidade="GERAL";
    @Column(precision=12,scale=2) private BigDecimal orcamento;
    @Column(nullable=false,columnDefinition="text") private String categorias="[]";
    @Column(nullable=false,length=500) private String componentes="";
    public ClienteModel getCliente() { return cliente; }
    public void setCliente(ClienteModel value) { cliente=value; }
    public String getFinalidade() { return finalidade; }
    public void setFinalidade(String value) { finalidade=value; }
    public BigDecimal getOrcamento() { return orcamento; }
    public void setOrcamento(BigDecimal value) { orcamento=value; }
    public String getCategorias() { return categorias; }
    public void setCategorias(String value) { categorias=value; }
    public String getComponentes() { return componentes; }
    public void setComponentes(String value) { componentes=value; }
}
