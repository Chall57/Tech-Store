package com.lucas.ecomm.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.SocketException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotWritableException;

class ApiExceptionHandlerTests {
    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void naoTentaEnviarErroQuandoOClienteInterrompeAResposta() {
        var erro = new HttpMessageNotWritableException("Resposta interrompida",
            new SocketException("Connection reset by peer"));

        assertThat(handler.inesperado(erro)).isNull();
    }

    @Test
    void preservaErro500SemExporDetalhesInternos() {
        var resposta = handler.inesperado(new IllegalStateException("Detalhe interno"));

        assertThat(resposta).isNotNull();
        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(resposta.getBody()).isNotNull();
        assertThat(resposta.getBody().message()).isEqualTo("Não foi possível concluir a operação. Tente novamente.");
        assertThat(resposta.getBody().fields()).isEmpty();
    }
}
