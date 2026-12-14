package com.lucas.ecomm.venda.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record AtualizarPedidoClienteRequest(
    @NotBlank String status,
    @Size(max=200) String motivoCancelamento,
    @PastOrPresent(message="A data de recebimento não pode ser futura.") LocalDate dataRecebimento,
    @Size(max=1000) String observacoes
) {}
