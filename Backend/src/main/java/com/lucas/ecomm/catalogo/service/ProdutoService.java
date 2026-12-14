package com.lucas.ecomm.catalogo.service;
import com.lucas.ecomm.catalogo.model.*;
import com.lucas.ecomm.catalogo.repository.*;
import com.lucas.ecomm.catalogo.dto.*;
import com.lucas.ecomm.shared.api.RegraException;
import com.lucas.ecomm.shared.service.AuditoriaService;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Transactional(readOnly=true)
public class ProdutoService {
    private final ProdutoRepository produtos; private final EstoqueRepository estoques;
    private final CategoriaRepository categorias; private final GrupoPrecificacaoRepository grupos;
    private final AuditoriaService auditoria;
    private final EntradaEstoqueRepository entradas;
    private final RegistroEntradaEstoqueService registro;
    private final MovimentacaoEstoqueService movimentacoes;
    public ProdutoService(ProdutoRepository produtos, EstoqueRepository estoques, CategoriaRepository categorias, GrupoPrecificacaoRepository grupos, AuditoriaService auditoria,EntradaEstoqueRepository entradas,RegistroEntradaEstoqueService registro,MovimentacaoEstoqueService movimentacoes) {
        this.produtos=produtos; this.estoques=estoques; this.categorias=categorias; this.grupos=grupos; this.auditoria=auditoria;
        this.entradas=entradas;
        this.registro=registro; this.movimentacoes=movimentacoes;
    }
    public ProdutoModel exigir(UUID id) { return produtos.findById(id).orElseThrow(()->RegraException.inexistente("Produto não encontrado.")); }
    private ProdutoResponse resposta(ProdutoModel p) {
        var e=estoques.findByProdutoId(p.getId()).orElseThrow(()->RegraException.conflito("Produto sem registro de estoque."));
        return resposta(p,e);
    }
    private ProdutoResponse resposta(ProdutoModel p,EstoqueModel e) {
        return new ProdutoResponse(p.getId(),p.getNome(),p.getMarca(),p.getDescricao(),p.getImagem(),p.getPreco(),p.getCusto(),p.getAtivo(),
            p.getGrupoPrecificacao().getId(),p.getCategorias().stream().map(c->new ProdutoResponse.Dominio(c.getId(),c.getNome())).toList(),e.getQuantidade(),e.getReservado(),p.getJustificativaStatus(),p.getCategoriaStatus(),
            p.getAlturaCm(),p.getLarguraCm(),p.getProfundidadeCm(),p.getPesoKg(),p.getCodigoBarras());
    }

    public List<ProdutoResponse> listar() { return listar(Map.of()); }
    public List<ProdutoResponse> listar(Map<String,String> filtros) {
        var lista=produtos.findAll((root,query,cb)->{
            var condicoes=new ArrayList<jakarta.persistence.criteria.Predicate>();
            for(String campo:List.of("nome","marca","descricao","codigoBarras")) {
                var valor=filtros.get(campo);
                if(valor!=null&&!valor.isBlank()) {
                    var busca=valor.strip().toLowerCase(Locale.ROOT).replace("\\","\\\\").replace("%","\\%").replace("_","\\_");
                    condicoes.add(cb.like(cb.lower(root.get(campo)),"%"+busca+"%",'\\'));
                }
            }
            for(String campo:List.of("alturaCm","larguraCm","profundidadeCm","pesoKg")) {
                var valor=filtros.get(campo);
                if(valor==null||valor.isBlank()) continue;
                try {
                    var numero=new BigDecimal(valor.strip());
                    if(numero.signum()<=0) throw new NumberFormatException();
                    condicoes.add(cb.equal(root.get(campo),numero));
                } catch(NumberFormatException e) { throw RegraException.invalido("Medida física inválida na consulta."); }
            }
            for(String campo:List.of("id","categoriaId","grupoPrecificacaoId")) {
                var valor=filtros.get(campo);
                if(valor==null||valor.isBlank()) continue;
                UUID id;
                try { id=UUID.fromString(valor.strip()); }
                catch(IllegalArgumentException e) { throw RegraException.invalido("Código de produto, categoria ou grupo inválido."); }
                condicoes.add(cb.equal(campo.equals("id")?root.get("id"):
                    campo.equals("categoriaId")?root.join("categorias").get("id"):root.get("grupoPrecificacao").get("id"),id));
            }
            var ativo=filtros.get("ativo");
            if(ativo!=null&&!ativo.isBlank()) {
                if(!List.of("true","false").contains(ativo)) throw RegraException.invalido("Status de produto inválido.");
                condicoes.add(cb.equal(root.get("ativo"),Boolean.parseBoolean(ativo)));
            }
            query.distinct(true);
            return cb.and(condicoes.toArray(jakarta.persistence.criteria.Predicate[]::new));
        },org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC,"criadoEm").and(org.springframework.data.domain.Sort.by("id")));
        if(lista.isEmpty()) return List.of();
        var saldos=estoques.findByProdutoIdIn(lista.stream().map(ProdutoModel::getId).toList()).stream()
            .collect(java.util.stream.Collectors.toMap(e->e.getProduto().getId(),e->e));
        return lista.stream().map(p->{
            var saldo=saldos.get(p.getId());
            if(saldo==null) throw RegraException.conflito("Produto sem registro de estoque.");
            return resposta(p,saldo);
        }).toList();
    }
    public ProdutoResponse consultar(UUID id) { return resposta(exigir(id)); }
    public Map<String,List<ProdutoResponse.Dominio>> dominios() {
        return Map.of("categorias",categorias.findAll().stream().map(c->new ProdutoResponse.Dominio(c.getId(),c.getNome())).toList(),
            "grupos",grupos.findAll().stream().map(g->new ProdutoResponse.Dominio(g.getId(),g.getNome())).toList());
    }
    @Transactional public ProdutoResponse salvar(UUID id, ProdutoRequest r,String perfil) {
        if(produtos.existsByCodigoBarrasAndIdNot(r.codigoBarras().strip(),id==null?new UUID(0,0):id))
            throw RegraException.conflito("Código de barras já cadastrado.");
        var grupo=grupos.findById(r.grupoPrecificacaoId()).orElseThrow(()->RegraException.invalido("Grupo de precificação inexistente."));
        var cats=categorias.findAllById(r.categorias());
        if(cats.size()!=r.categorias().size()) throw RegraException.invalido("Categoria inexistente.");
        var minimo=r.custo().multiply(BigDecimal.ONE.add(grupo.getMargemMinima().movePointLeft(2))).setScale(2,java.math.RoundingMode.CEILING);
        boolean abaixoMargem=r.preco().compareTo(minimo)<0;
        if(abaixoMargem) {
            if(!Boolean.TRUE.equals(r.autorizarAbaixoMargem())) throw RegraException.invalido("Preço abaixo da margem mínima do grupo de precificação.");
            if(!"ADMIN".equals(perfil)) throw new RegraException(org.springframework.http.HttpStatus.FORBIDDEN,"Somente o administrador responsável pela gerência pode autorizar preço abaixo da margem.");
            if(r.responsavelAutorizacao()==null||r.responsavelAutorizacao().isBlank()||r.justificativaPreco()==null||r.justificativaPreco().isBlank())
                throw RegraException.invalido("Informe o responsável e a justificativa da autorização de preço.");
        }
        var p=id==null?new ProdutoModel():exigir(id);
        // RF0051, RN0050 — Protege o saldo para a entrada formal.
        var e=id==null?new EstoqueModel():estoques.bloquear(id).orElseThrow();
        if(id!=null&&(r.quantidade()!=e.getQuantidade()||r.estoqueInicial()!=null))
            throw RegraException.invalido("Altere o saldo por uma entrada de estoque com fornecedor, quantidade, custo e data.");
        if(id==null&&r.quantidade()>0&&r.estoqueInicial()==null)
            throw RegraException.invalido("Informe fornecedor e data para registrar a entrada do estoque inicial.");
        var antes=id==null?null:resposta(p);
        var maior=id==null?null:entradas.maiorCusto(id);
        if(maior!=null&&r.custo().compareTo(maior)<0) throw RegraException.invalido("O custo não pode ser inferior ao maior custo das entradas registradas.");
        if((id!=null&&p.getAtivo()!=r.ativo())||(id==null&&!r.ativo())) {
            if(r.justificativaStatus()==null||r.justificativaStatus().isBlank()||r.categoriaStatus()==null||r.categoriaStatus().isBlank())
                throw RegraException.invalido("Informe justificativa e categoria para ativar ou inativar o produto.");
            p.setJustificativaStatus(r.justificativaStatus().strip()); p.setCategoriaStatus(r.categoriaStatus().strip());
        }
        p.setNome(r.nome().strip()); p.setMarca(r.marca().strip()); p.setDescricao(r.descricao().strip()); p.setImagem(r.imagem());
        p.setAlturaCm(r.alturaCm()); p.setLarguraCm(r.larguraCm()); p.setProfundidadeCm(r.profundidadeCm());
        p.setPesoKg(r.pesoKg()); p.setCodigoBarras(r.codigoBarras().strip());
        p.setPreco(r.preco()); p.setCusto(r.custo()); p.setAtivo(r.ativo()); p.setGrupoPrecificacao(grupo); p.setCategorias(new HashSet<>(cats));
        produtos.saveAndFlush(p);
        if(id==null) {
            movimentacoes.preparar(MovimentacaoEstoqueService.Tipo.CADASTRO,p.getId(),null,null);
            e.setProduto(p); e.setQuantidade(0); estoques.saveAndFlush(e);
            movimentacoes.limpar();
            if(r.quantidade()>0) {
                registro.registrar(p,e,r.estoqueInicial().fornecedorId(),r.quantidade(),r.custo(),r.estoqueInicial().dataEntrada());
                // RN0014
                p.setPreco(r.preco()); produtos.flush();
            }
        }
        var depois=resposta(p); auditoria.registrar(id==null?"CADASTRAR":"ALTERAR","Produto:"+p.getId(),antes,depois);
        if(abaixoMargem) auditoria.registrar("AUTORIZAR_PRECO_ABAIXO_MARGEM","Produto:"+p.getId(),antes,
            Map.of("preco",p.getPreco(),"custo",p.getCusto(),"margemMinima",grupo.getMargemMinima(),"precoMinimo",minimo,
                "responsavelAutorizacao",r.responsavelAutorizacao().strip(),"justificativa",r.justificativaPreco().strip()));
        return depois;
    }
}
