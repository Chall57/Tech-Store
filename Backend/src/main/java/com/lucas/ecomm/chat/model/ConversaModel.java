package com.lucas.ecomm.chat.model;

import com.lucas.ecomm.cliente.model.ClienteModel;
import com.lucas.ecomm.shared.model.BaseModel;
import jakarta.persistence.*;
import java.time.Instant;

@Entity @Table(name="chat_conversas")
public class ConversaModel extends BaseModel {
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="cliente_id")
    private ClienteModel cliente;
    @Column(nullable=false,length=100) private String titulo;
    @Column(nullable=false) private boolean processando;
    private Instant processamentoInicio;
    public ClienteModel getCliente() { return cliente; }
    public void setCliente(ClienteModel value) { cliente=value; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String value) { titulo=value; }
    public boolean getProcessando() { return processando; }
    public void setProcessando(boolean value) { processando=value; processamentoInicio=value?Instant.now():null; }
    public Instant getProcessamentoInicio() { return processamentoInicio; }
}
