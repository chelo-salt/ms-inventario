package cl.municipalidad.inventario.dto.response;

import cl.municipalidad.inventario.entity.ItemInventario;

public record ArticuloCatalogo(Long id, String nombre, Long idRecinto, Integer stockDisponible, Double precio,
                               String categoria, String descripcion, String imagen, Integer stockTotal, boolean activo) {
    public static ArticuloCatalogo of(ItemInventario item) {
        return new ArticuloCatalogo(item.getIdItem(), item.getNombre(), item.getIdRecintoForaneo(),
                item.getStockDisponible(), item.getPrecioArriendo(), item.getCategoria(), item.getDescripcion(),
                item.getImagen(), item.getStockTotal(), !Boolean.FALSE.equals(item.getActivo()));
    }
}
