package com.lucas.ecomm.chat.dto;

import jakarta.validation.constraints.*;
import java.util.Map;

public final class TreinamentoChatDto {
    private TreinamentoChatDto() {}
    public record Curadoria(@NotNull Boolean util,@Size(max=4000) String correcao) {}
    public record Preparacao(@NotBlank @Pattern(regexp="[a-zA-Z0-9._-]{1,80}") String versao,
        @NotBlank @Size(max=150) String modeloBase,@NotBlank @Pattern(regexp="[a-f0-9]{64}") String datasetSha256,
        @Min(1) int exemplosVendas,@Min(1) int exemplosFeedback,@NotNull Map<String,Object> configuracao) {}
    public record Resultado(@NotBlank @Size(max=150) String modeloResultado,
        @NotBlank @Pattern(regexp="[a-f0-9]{64}") String artefatoSha256,
        @Min(1) int passos,@NotBlank @Pattern(regexp="[a-f0-9]{64}") String adaptadorAntes,
        @NotBlank @Pattern(regexp="[a-f0-9]{64}") String adaptadorDepois,
        @NotNull Map<String,Object> metricas) {}
}
