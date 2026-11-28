package cl.municipalidad.inventario.dto.request;

import jakarta.validation.constraints.*;

public record EditarArticulo(@NotBlank @Size(min = 3, max = 100) String nombre,
                            @NotNull @Pattern(regexp = "Implementos|Indumentaria") String categoria,
                            @NotNull @Min(1) @Max(999) Integer stock,
                            @NotNull @Min(1) @Max(10000000) Integer precio,
                            @NotBlank @Size(min = 10, max = 1000) String descripcion,
                            @NotBlank @Size(max = 410000) String imagen,
                            @NotNull @Positive Long idRecinto) {}
