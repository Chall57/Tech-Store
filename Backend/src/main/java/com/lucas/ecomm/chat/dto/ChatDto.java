package com.lucas.ecomm.chat.dto;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
public final class ChatDto {
    private ChatDto() {}
    public record Envio(@NotNull UUID chaveOperacao,@NotBlank @Size(max=1000) String texto) {}
    public record Avaliacao(@NotNull Boolean util,@Size(max=500) String comentario) {}
    public record Preferencias(@NotBlank @Pattern(regexp="GERAL|JOGOS|PRODUTIVIDADE|CRIACAO") String finalidade,
        @DecimalMin("0.01") @Digits(integer=8,fraction=2) BigDecimal orcamento,
        @NotNull @Size(max=10) List<@NotNull UUID> categorias,@Size(max=500) String componentes) {}
    public record Produto(UUID id,String nome,String descricao,BigDecimal preco,int disponivel,List<String> categorias,String imagem,String motivo) {}
    public record Feedback(UUID id,boolean util,String comentario,Instant atualizadoEm) {}
    public record Mensagem(UUID id,String papel,String texto,String estado,String modelo,Instant criadoEm,
        List<Produto> produtos,Feedback feedback,Long duracaoMs) {}
    public record Resumo(UUID id,String titulo,Instant criadoEm) {}
    public record Conversa(UUID id,String titulo,List<Mensagem> mensagens,boolean processando) {}
    public record Situacao(boolean disponivel,String modelo,String mensagem) {}
}
