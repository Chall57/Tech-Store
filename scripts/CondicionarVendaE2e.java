import java.nio.file.*;
import java.sql.*;
import java.util.*;

/** Ajusta prazo e saldo dos dados Cypress. */
class CondicionarVendaE2e {
    public static void main(String[] args) throws Exception {
        UUID cliente=UUID.fromString(args[1]), referencia=UUID.fromString(args[4]);
        String operacao=args[2]; int valor=Integer.parseInt(args[3]);
        String schema=args.length>5?args[5]:"techstore_e2e", execucao=args.length>6?args[6]:"";
        if(!Set.of("public","techstore_e2e").contains(schema)) throw new IllegalArgumentException("Schema de teste inválido.");
        if(schema.equals("public")) UUID.fromString(execucao);
        if(!Set.of("prazo","estoque","cupom","pagamento").contains(operacao)) throw new IllegalArgumentException("Operação de teste desconhecida.");
        if(operacao.equals("prazo")&&(valor < -60 || valor > 1800) || operacao.equals("estoque")&&(valor < 0 || valor > 100)
            || operacao.equals("pagamento")&&(valor < 0 || valor > 120))
            throw new IllegalArgumentException("Condição de teste fora dos limites.");
        var settings=new Properties();
        try(var reader=Files.newBufferedReader(Path.of(args[0]))) { settings.load(reader); }
        String url=settings.getProperty("DB_URL", "");
        if(!url.matches("jdbc:postgresql://(localhost|127\\.0\\.0\\.1):5432/[^?;]+"))
            throw new IllegalArgumentException("A tarefa requer PostgreSQL local, sem parâmetros de redirecionamento de schema.");
        try(var db=DriverManager.getConnection(url,settings.getProperty("DB_USERNAME"),settings.getProperty("DB_PASSWORD"))) {
            db.setSchema(schema); db.setAutoCommit(false);
            try {
                try(var contexto=db.prepareStatement("select set_config('techstore.estoque.responsavel',?,true)")) {
                    contexto.setString(1,"CYPRESS:"+execucao); contexto.execute();
                }
                // Confere a origem do dado de teste.
                try(var q=db.prepareStatement("SELECT id FROM clientes WHERE id=? AND email LIKE ? AND criado_em > now()-interval '2 hours' FOR UPDATE")) {
                    q.setObject(1,cliente); q.setString(2,"cypress-"+(schema.equals("public")?execucao+"-":"")+"%@techstore.test");
                    try(var r=q.executeQuery()) { if(!r.next()) throw new IllegalArgumentException("Só é permitido alterar uma fixture recente de cliente Cypress."); }
                }
                switch(operacao) {
                    case "pagamento" -> {
                        // RN0044 — Altera apenas o prazo do teste.
                        try(var q=db.prepareStatement("UPDATE pedidos SET pagamento_agendado_em=clock_timestamp() + (? * interval '1 second') WHERE id=? AND cliente_id=? AND status='EM PROCESSAMENTO'")) {
                            q.setInt(1,valor); q.setObject(2,referencia); q.setObject(3,cliente); exigirUm(q.executeUpdate());
                        }
                    }
                    case "prazo" -> {
                        try(var q=db.prepareStatement("UPDATE carrinhos SET expira_em=clock_timestamp() + (? * interval '1 second') WHERE cliente_id=? AND EXISTS (SELECT 1 FROM itens_carrinho i WHERE i.carrinho_id=carrinhos.id AND i.removido_em IS NULL)")) {
                            q.setInt(1,valor); q.setObject(2,cliente); exigirUm(q.executeUpdate());
                        }
                    }
                    case "estoque" -> {
                        // RN0032 — Simula ajuste externo que reduz a reserva.
                        // Preserva reservado <= quantidade.
                        try(var q=db.prepareStatement("SELECT e.id FROM estoques e JOIN produtos p ON p.id=e.produto_id WHERE p.id=? AND p.criado_em>now()-interval '2 hours' AND EXISTS (SELECT 1 FROM itens_carrinho i JOIN carrinhos c ON c.id=i.carrinho_id WHERE i.produto_id=p.id AND c.cliente_id=? AND i.removido_em IS NULL) AND NOT EXISTS (SELECT 1 FROM itens_carrinho i JOIN carrinhos c ON c.id=i.carrinho_id WHERE i.produto_id=p.id AND c.cliente_id<>? AND i.removido_em IS NULL) AND NOT EXISTS (SELECT 1 FROM itens_pedido i WHERE i.produto_id=p.id) FOR UPDATE OF e")) {
                            q.setObject(1,referencia); q.setObject(2,cliente); q.setObject(3,cliente);
                            try(var r=q.executeQuery()) { if(!r.next()) throw new IllegalArgumentException("Produto deve pertencer exclusivamente ao carrinho desta fixture e não ter vendas."); }
                        }
                        try(var q=db.prepareStatement("UPDATE estoques SET quantidade=?,reservado=0 WHERE produto_id=?")) {
                            q.setInt(1,valor); q.setObject(2,referencia); exigirUm(q.executeUpdate());
                        }
                        try(var q=db.prepareStatement("UPDATE itens_carrinho i SET reservado=false FROM carrinhos c WHERE c.id=i.carrinho_id AND c.cliente_id=? AND i.produto_id=? AND i.removido_em IS NULL")) {
                            q.setObject(1,cliente); q.setObject(2,referencia); exigirUm(q.executeUpdate());
                        }
                    }
                    case "cupom" -> {
                        try(var q=db.prepareStatement("UPDATE cupons SET validade=CURRENT_DATE-1 WHERE id=? AND cliente_id=? AND criado_em>now()-interval '2 hours'")) {
                            q.setObject(1,referencia); q.setObject(2,cliente); exigirUm(q.executeUpdate());
                        }
                    }
                }
                db.commit(); System.out.println("{\"schema\":\""+schema+"\",\"operacao\":\""+operacao+"\",\"aplicado\":true}");
            } catch(Exception erro) { db.rollback(); throw erro; }
        }
    }
    private static void exigirUm(int afetados) {
        if(afetados!=1) throw new IllegalArgumentException("A condição deve atingir exatamente um registro de teste.");
    }
}
