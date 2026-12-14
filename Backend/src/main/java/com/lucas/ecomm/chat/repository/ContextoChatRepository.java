package com.lucas.ecomm.chat.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ContextoChatRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public ContextoChatRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record Item(UUID id,String nome,String descricao,BigDecimal preco,int disponivel,List<String> categorias,String imagem) {}
    public record Compra(String produto,String categorias,int quantidade,Instant data) {}
    public List<Item> catalogo() {
        return jdbc.query("""
            WITH disponiveis AS (
              SELECT p.id,p.nome,p.descricao,p.preco,p.atualizado_em,e.quantidade-e.reservado disponivel,p.imagem,
                string_agg(DISTINCT c.nome,'|' ORDER BY c.nome) categorias
              FROM produtos p JOIN estoques e ON e.produto_id=p.id
              JOIN produto_categorias pc ON pc.produto_id=p.id JOIN categorias c ON c.id=pc.categoria_id
              WHERE p.ativo AND e.quantidade>e.reservado GROUP BY p.id,e.quantidade,e.reservado
            ), distintos AS (
              SELECT DISTINCT ON (lower(nome)) * FROM disponiveis ORDER BY lower(nome),atualizado_em DESC,id
            ), variados AS (
              SELECT *,row_number() OVER(PARTITION BY categorias ORDER BY preco,id) posicao FROM distintos
            )
            SELECT * FROM variados ORDER BY posicao,preco,id LIMIT 200
            """,Map.of(),(rs,n)->new Item(rs.getObject("id",UUID.class),rs.getString("nome"),rs.getString("descricao"),
                rs.getBigDecimal("preco"),rs.getInt("disponivel"),List.of(rs.getString("categorias").split("\\|")),rs.getString("imagem")));
    }
    public List<Compra> historico(UUID cliente) {
        return jdbc.query("""
            SELECT i.nome_produto,coalesce(string_agg(DISTINCT hc.nome_categoria,'|'),'') categorias,
              max(i.quantidade) quantidade,p.criado_em
            FROM pedidos p JOIN itens_pedido i ON i.pedido_id=p.id
            LEFT JOIN item_pedido_categorias hc ON hc.item_pedido_id=i.id
            WHERE p.cliente_id=:cliente AND p.status='ENTREGUE'
            GROUP BY p.id,i.id ORDER BY p.criado_em DESC,i.id LIMIT 24
            """,Map.of("cliente",cliente),(rs,n)->new Compra(rs.getString("nome_produto"),rs.getString("categorias"),
                rs.getInt("quantidade"),rs.getTimestamp("criado_em").toInstant()));
    }
    public List<Map<String,Object>> vendasParaTreino() {
        return jdbc.queryForList("""
            SELECT p.id pedido_id,p.cliente_id,p.criado_em,i.id item_id,i.nome_produto,i.quantidade,
              i.preco_unitario,string_agg(DISTINCT hc.nome_categoria,'|') categorias
            FROM pedidos p JOIN itens_pedido i ON i.pedido_id=p.id
            JOIN item_pedido_categorias hc ON hc.item_pedido_id=i.id
            WHERE p.status='ENTREGUE' GROUP BY p.id,i.id ORDER BY p.criado_em DESC LIMIT 1200
            """,Map.of());
    }
}
