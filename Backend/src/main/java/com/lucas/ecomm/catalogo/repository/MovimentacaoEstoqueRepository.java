package com.lucas.ecomm.catalogo.repository;

import com.lucas.ecomm.catalogo.model.MovimentacaoEstoqueModel;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface MovimentacaoEstoqueRepository extends JpaRepository<MovimentacaoEstoqueModel,UUID> {
    @EntityGraph(attributePaths={"estoque","estoque.produto","fornecedor"})
    @Query("select m from MovimentacaoEstoqueModel m where (:produtoId is null or m.estoque.produto.id=:produtoId) order by m.sequencia desc")
    List<MovimentacaoEstoqueModel> consultar(@Param("produtoId") UUID produtoId,Pageable pagina);
}
