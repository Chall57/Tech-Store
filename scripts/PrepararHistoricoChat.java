import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;

/** Histórico fictício idempotente para RNF0044 (IA). */
class PrepararHistoricoChat {
    static final String EXECUCAO=System.getProperty("techstore.fixture.run","");
    static UUID id(String key) { return UUID.nameUUIDFromBytes(("techstore:chat:v1:"+(EXECUCAO.isBlank()?"":EXECUCAO+":")+key).getBytes(StandardCharsets.UTF_8)); }
    static int executar(Connection db,String sql,Object... values) throws SQLException {
        try(var q=db.prepareStatement(sql)) { for(int n=0;n<values.length;n++) q.setObject(n+1,values[n]); return q.executeUpdate(); }
    }
    record Produto(UUID id,String nome,BigDecimal preco,String categorias) {}
    static int historicoAmplo(Connection db,String schema,UUID[] clientes) throws SQLException {
        var catalogo=new ArrayList<Produto>();
        try(var q=db.prepareStatement("SELECT p.id,p.nome,p.preco,string_agg(c.nome,'|' ORDER BY c.nome) categorias FROM produtos p JOIN produto_categorias pc ON pc.produto_id=p.id JOIN categorias c ON c.id=pc.categoria_id WHERE p.ativo GROUP BY p.id ORDER BY p.nome,p.id")) {
            try(var rs=q.executeQuery()) { while(rs.next()) catalogo.add(new Produto(rs.getObject("id",UUID.class),rs.getString("nome"),rs.getBigDecimal("preco"),rs.getString("categorias"))); }
        }
        if(catalogo.size()<6) throw new IllegalStateException("Prepare ao menos seis produtos antes da importação histórica.");
        int adicionados=0;
        for(int mes=0;mes<23;mes++) {
            var competencia=YearMonth.of(2025,1).plusMonths(mes);
            for(int n=0;n<6+mes%6;n++) {
                var pedido=id("historico-amplo-v2:"+schema+":"+competencia+":"+n);
                try(var q=db.prepareStatement("SELECT 1 FROM pedidos WHERE id=?")) {
                    q.setObject(1,pedido);try(var rs=q.executeQuery()) { if(rs.next()) continue; }
                }
                int perfil=(mes+n)%2; var cliente=clientes[perfil];
                var pessoais=catalogo.stream().filter(p->perfil==0?p.categorias().matches(".*(Placas de vídeo|Processadores).*"):p.categorias().matches(".*(Memórias RAM|Armazenamento).*" )).toList();
                var outros=catalogo.stream().filter(p->!pessoais.contains(p)).toList();
                var itens=new ArrayList<Object[]>(); BigDecimal subtotal=BigDecimal.ZERO; int unidades=0;
                for(int j=0;j<1+(mes+n)%4;j++) {
                    var opcoes=(n+j)%7==0&&!outros.isEmpty()?outros:pessoais;
                    if(opcoes.isEmpty()) opcoes=catalogo;
                    var produto=opcoes.get(Math.floorMod(mes*11+n*3+j,opcoes.size()));
                    if(itens.stream().anyMatch(i->i[0].equals(produto.id()))) continue;
                    int quantidade=1+Math.floorMod(mes+n+j,3);unidades+=quantidade;
                    var fator=new BigDecimal("0.85").add(new BigDecimal("0.05").multiply(BigDecimal.valueOf((mes+n+j)%6)));
                    var preco=produto.preco().multiply(fator).setScale(2,java.math.RoundingMode.HALF_UP);
                    subtotal=subtotal.add(preco.multiply(BigDecimal.valueOf(quantidade)));
                    itens.add(new Object[]{produto.id(),produto.nome(),preco,quantidade});
                }
                var frete=new BigDecimal("14.90").add(new BigDecimal("2.00").multiply(BigDecimal.valueOf(unidades-1)));
                var total=subtotal.add(frete);
                String status=switch((mes*3+n)%20) {case 0->"CANCELADO";case 1,2->"REPROVADA";case 3,4->"APROVADA";case 5,6,7->"EM TRANSPORTE";default->"ENTREGUE";};
                var data=Timestamp.from(competencia.atDay(1+(mes*3+n*7)%22).atTime(10+n%10,15).atZone(ZoneId.of("America/Sao_Paulo")).toInstant());
                executar(db,"INSERT INTO pedidos(id,cliente_id,endereco_entrega,total,subtotal,frete,status,criado_em,atualizado_em,controla_estoque) VALUES(?,?,?,?,?,?,?,?,?,false)",pedido,cliente,perfil==0?"Endereço fictício de Arujá/SP":"Endereço fictício de Mogi das Cruzes/SP",total,subtotal,frete,status,data,data);
                for(int j=0;j<itens.size();j++) {
                    var item=itens.get(j);var itemId=id(pedido+":item:"+j);
                    executar(db,"INSERT INTO itens_pedido(id,pedido_id,produto_id,nome_produto,preco_unitario,quantidade,criado_em,atualizado_em) VALUES(?,?,?,?,?,?,?,?)",itemId,pedido,item[0],item[1],item[2],item[3],data,data);
                    executar(db,"INSERT INTO item_pedido_categorias(item_pedido_id,categoria_id,nome_categoria) SELECT ?,c.id,c.nome FROM produto_categorias pc JOIN categorias c ON c.id=pc.categoria_id WHERE pc.produto_id=?",itemId,item[0]);
                }
                String pagamento=status.equals("REPROVADA")?"REPROVADO":status.equals("CANCELADO")?"CANCELADO":"APROVADO";
                int cartoes=n%3==0?2:1;var primeiro=total.divide(BigDecimal.valueOf(cartoes),2,java.math.RoundingMode.DOWN);
                for(int j=0;j<cartoes;j++) {
                    var valor=j==0?primeiro:total.subtract(primeiro);
                    executar(db,"INSERT INTO pagamentos(id,pedido_id,valor,status,referencia,bandeira,cartao_final,criado_em,atualizado_em) VALUES(?,?,?,?,'HISTORICO-CHAT-V2',?,?,?,?)",id(pedido+":pagamento:"+j),pedido,valor,pagamento,j==0?"Visa":"Mastercard",j==0?"1111":"4444",data,data);
                }
                executar(db,"INSERT INTO auditorias(id,responsavel,operacao,entidade,alteracoes) VALUES(?,'MASSA_CHAT_V2','IMPORTAR_HISTORICO',?,'{\"origem\":\"massa fictícia janeiro2025-novembro2026\",\"precosHistoricos\":\"variação fictícia da referência do catálogo\",\"estoque\":\"sem movimentar a posição atual\"}')",id(pedido+":auditoria"),"Pedido:"+pedido);
                adicionados++;
            }
        }
        return adicionados;
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=5&&!(args.length==6&&args[5].equals("--historico-2025-2026"))) throw new IllegalArgumentException("Informe .env, schema, dois clientes e seis produtos separados por vírgula.");
        String schema=args[1];
        if(!Set.of("public","techstore_e2e").contains(schema)) throw new IllegalArgumentException("Schema não permitido.");
        var props=new Properties(); try(var reader=Files.newBufferedReader(Path.of(args[0]),StandardCharsets.UTF_8)) { props.load(reader); }
        var clients=new UUID[]{UUID.fromString(args[2]),UUID.fromString(args[3])};
        var products=Arrays.stream(args[4].split(",")).map(UUID::fromString).toArray(UUID[]::new);
        if(products.length!=6) throw new IllegalArgumentException("A massa exige os seis produtos pesquisados.");
        try(var db=DriverManager.getConnection(props.getProperty("DB_URL"),props.getProperty("DB_USERNAME"),props.getProperty("DB_PASSWORD"))) {
            db.setSchema(schema); db.setAutoCommit(false);
            try {
                int adicionados=0;
                if(args.length==6) {
                    adicionados=historicoAmplo(db,schema,clients);
                    String validacao;
                    try(var q=db.prepareStatement("""
                        WITH base AS (SELECT p.* FROM pedidos p WHERE EXISTS(SELECT 1 FROM pagamentos pg WHERE pg.pedido_id=p.id AND pg.referencia='HISTORICO-CHAT-V2'))
                        SELECT count(*) pedidos,count(DISTINCT to_char(criado_em AT TIME ZONE 'America/Sao_Paulo','YYYY-MM')) meses,
                          count(*) FILTER(WHERE status='ENTREGUE') entregues,
                          count(*) FILTER(WHERE total<>subtotal+frete OR subtotal<>(SELECT sum(i.quantidade*i.preco_unitario) FROM itens_pedido i WHERE i.pedido_id=base.id)
                            OR total<>(SELECT sum(pg.valor) FROM pagamentos pg WHERE pg.pedido_id=base.id)) inconsistentes
                        FROM base
                        """)) {
                        try(var rs=q.executeQuery()) {rs.next();
                            if(rs.getInt("inconsistentes")!=0||rs.getInt("meses")!=23) throw new IllegalStateException("A massa não passou na conferência de valores e competências.");
                            validacao="{\"pedidos\":"+rs.getInt("pedidos")+",\"meses\":"+rs.getInt("meses")+",\"entregues\":"+rs.getInt("entregues")+",\"inconsistencias\":0}";
                        }
                    }
                    db.commit();
                    System.out.println("{\"novosPedidos\":"+adicionados+",\"periodo\":\"2025-01 a 2026-11\",\"schema\":\""+schema+"\",\"validacao\":"+validacao+"}");return;
                }
                int legadosInativados=0;
                if(schema.equals("techstore_e2e")) {
                    try(var q=db.prepareStatement("UPDATE produtos SET ativo=false,justificativa_status='Massa antiga substituída pelos produtos da demonstração do chat',categoria_status='FORA DE MERCADO',atualizado_em=now() WHERE ativo=true AND nome LIKE 'Hardware Cypress %' RETURNING id")) {
                        try(var rs=q.executeQuery()) { while(rs.next()) {
                            var produto=rs.getObject("id",UUID.class);
                            executar(db,"INSERT INTO auditorias(id,responsavel,operacao,entidade,alteracoes) VALUES(?,'MASSA_CHAT_V1','INATIVAR_MASSA_ANTIGA_E2E',?,'{\"ativo\":false,\"motivo\":\"Preparação do catálogo de teste\"}')",UUID.randomUUID(),"Produto:"+produto);
                            legadosInativados++;
                        } }
                    }
                }
                for(int perfil=0;perfil<clients.length;perfil++) {
                    var cliente=clients[perfil];
                    executar(db,"UPDATE clientes SET perfil_selecionavel=? WHERE id=?",EXECUCAO.isBlank(),cliente);
                    int[] choices=perfil==0?new int[]{0,1,2,0,1,2}:new int[]{5,4,5,3,4,5};
                    for(int n=0;n<36;n++) {
                        var pedido=id(schema+":"+cliente+":pedido:"+n);
                        boolean exists; try(var q=db.prepareStatement("SELECT EXISTS(SELECT 1 FROM pedidos WHERE id=?)")) {
                            q.setObject(1,pedido); try(var rs=q.executeQuery()){rs.next();exists=rs.getBoolean(1);}
                        }
                        if(exists) continue;
                        String status=n%13==0?"CANCELADO":n%11==0?"REPROVADA":n%17==0?"APROVADA":"ENTREGUE";
                        var dia=YearMonth.of(2025,12).plusMonths(n%12).atDay(5+n%14);
                        var when=Timestamp.from(dia.atTime(12,0).atZone(ZoneId.of("America/Sao_Paulo")).toInstant());
                        var itens=new ArrayList<Object[]>(); BigDecimal total=BigDecimal.ZERO;
                        for(int j=0;j<2;j++) {
                            UUID produto=products[choices[(n+j)%choices.length]]; int qty=1+(n+j)%2;
                            try(var q=db.prepareStatement("SELECT nome,preco FROM produtos WHERE id=?")) {
                                q.setObject(1,produto); try(var rs=q.executeQuery()) { if(!rs.next()) throw new IllegalStateException("Produto ausente.");
                                    var preco=rs.getBigDecimal("preco"); total=total.add(preco.multiply(BigDecimal.valueOf(qty)));
                                    itens.add(new Object[]{produto,rs.getString("nome"),preco,qty});
                                }
                            }
                        }
                        executar(db,"INSERT INTO pedidos(id,cliente_id,endereco_entrega,total,subtotal,status,criado_em,atualizado_em,controla_estoque) VALUES(?,?,?, ?,?,?,?, ?,false)",
                            pedido,cliente,perfil==0?"Endereço fictício de Arujá/SP":"Endereço fictício de Mogi das Cruzes/SP",total,total,status,when,when);
                        for(int j=0;j<itens.size();j++) {
                            var item=itens.get(j); var itemId=id(pedido+":item:"+j);
                            executar(db,"INSERT INTO itens_pedido(id,pedido_id,produto_id,nome_produto,preco_unitario,quantidade,criado_em,atualizado_em) VALUES(?,?,?,?,?,?,?,?)",itemId,pedido,item[0],item[1],item[2],item[3],when,when);
                            executar(db,"INSERT INTO item_pedido_categorias(item_pedido_id,categoria_id,nome_categoria) SELECT ?,c.id,c.nome FROM produto_categorias pc JOIN categorias c ON c.id=pc.categoria_id WHERE pc.produto_id=?",itemId,item[0]);
                        }
                        executar(db,"INSERT INTO pagamentos(id,pedido_id,valor,status,referencia,criado_em,atualizado_em) VALUES(?,?,?,?, 'HISTORICO-CHAT-V1',?,?)",id(pedido+":pagamento"),pedido,total,status.equals("REPROVADA")?"REPROVADO":status.equals("CANCELADO")?"CANCELADO":"APROVADO",when,when);
                        executar(db,"INSERT INTO auditorias(id,responsavel,operacao,entidade,alteracoes) VALUES(?, 'MASSA_CHAT_V1','IMPORTAR_HISTORICO',?,'{\"origem\":\"massa fictícia RNF0044 IA\",\"estoque\":\"posição atual cadastrada separadamente\"}')",id(pedido+":auditoria"),"Pedido:"+pedido);
                        adicionados++;
                    }
                }
                db.commit(); System.out.println("{\"novosPedidos\":"+adicionados+",\"legadosInativados\":"+legadosInativados+",\"schema\":\""+schema+"\"}");
            } catch(Exception e) { db.rollback(); throw e; }
        }
    }
}
