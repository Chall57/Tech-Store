package com.lucas.ecomm.support;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

public abstract class IntegracaoPostgres {
    @Autowired private JdbcTemplate bancoDaIntegracao;
    @BeforeEach
    void confirmaSchemaDaExecucao() {
        String esperado=System.getProperty("techstore.test.schema","techstore_integration");
        assertThat(bancoDaIntegracao.queryForObject("select current_schema()",String.class)).isEqualTo(esperado);
    }
}
