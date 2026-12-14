package com.lucas.ecomm.chat.model;

import com.lucas.ecomm.shared.model.BaseModel;
import jakarta.persistence.*;

@Entity @Table(name="chat_feedbacks")
public class FeedbackModel extends BaseModel {
    @OneToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="mensagem_id",unique=true) private MensagemModel mensagem;
    @Column(nullable=false) private boolean util;
    @Column(nullable=false,length=500) private String comentario="";
    @Column(nullable=false) private boolean revisado;
    @Column(columnDefinition="text") private String correcao;
    public MensagemModel getMensagem() { return mensagem; }
    public void setMensagem(MensagemModel value) { mensagem=value; }
    public boolean getUtil() { return util; }
    public void setUtil(boolean value) { util=value; }
    public String getComentario() { return comentario; }
    public void setComentario(String value) { comentario=value; }
    public boolean getRevisado() { return revisado; }
    public void setRevisado(boolean value) { revisado=value; }
    public String getCorrecao() { return correcao; }
    public void setCorrecao(String value) { correcao=value; }
}
