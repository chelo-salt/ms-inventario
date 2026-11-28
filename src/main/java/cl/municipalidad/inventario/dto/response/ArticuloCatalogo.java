package cl.municipalidad.inventario.dto.response;

public record ArticuloCatalogo(Long id, String nombre, Long idRecinto, Integer stockDisponible, Double precio) {}
