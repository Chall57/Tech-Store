package com.lucas.ecomm.chat.model;

import com.lucas.ecomm.shared.model.BaseModel;
import jakarta.persistence.*;
import java.util.UUID;

@Entity @Table(name="chat_mensagens")
public class MensagemModel extends BaseModel {
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="conversa_id") private ConversaModel conversa;
    @Column(nullable=false,length=20) private String papel;
    @Column(nullable=false,length=6000) private String texto;
    @Column(columnDefinition="text") private String contexto;
    @Column(columnDefinition="text") private String plano;
    @Column(columnDefinition="text") private String planoModelo;
    @Column(length=150) private String modelo;
    @Column(nullable=false,length=20) private String estado="OK";
    private UUID chaveOperacao;
    @OneToOne(fetch=FetchType.LAZY) @JoinColumn(name="resposta_a",unique=true) private MensagemModel respostaA;
    private Long duracaoMs;
    public ConversaModel getConversa() { return conversa; }
    public void setConversa(ConversaModel value) { conversa=value; }
    public String getPapel() { return papel; }
    public void setPapel(String value) { papel=value; }
    public String getTexto() { return texto; }
    public void setTexto(String value) { texto=value; }
    public String getContexto() { return contexto; }
    public void setContexto(String value) { contexto=value; }
    public String getPlano() { return plano; }
    public void setPlano(String value) { plano=value; }
    public String getPlanoModelo() { return planoModelo; }
    public void setPlanoModelo(String value) { planoModelo=value; }
    public String getModelo() { return modelo; }
    public void setModelo(String value) { modelo=value; }
    public String getEstado() { return estado; }
    public void setEstado(String value) { estado=value; }
    public UUID getChaveOperacao() { return chaveOperacao; }
    public void setChaveOperacao(UUID value) { chaveOperacao=value; }
    public MensagemModel getRespostaA() { return respostaA; }
    public void setRespostaA(MensagemModel value) { respostaA=value; }
    public Long getDuracaoMs() { return duracaoMs; }
    public void setDuracaoMs(Long value) { duracaoMs=value; }
}
