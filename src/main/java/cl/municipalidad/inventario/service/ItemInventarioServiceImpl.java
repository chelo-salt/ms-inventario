package cl.municipalidad.inventario.service;

import cl.municipalidad.inventario.entity.ItemInventario;
import cl.municipalidad.inventario.dto.request.EditarArticulo;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import cl.municipalidad.inventario.dto.request.SolicitudArriendoDTO;
import cl.municipalidad.inventario.dto.response.ResultadoArriendoDTO;
import cl.municipalidad.inventario.dto.response.ArticuloCatalogo;
import cl.municipalidad.inventario.exception.StockInsuficienteException;
import cl.municipalidad.inventario.repository.ItemInventarioRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ItemInventarioServiceImpl implements ItemInventarioService {

    private final ItemInventarioRepository repository;

    @Override
    @Transactional(readOnly = true)
    public List<ArticuloCatalogo> listarCatalogo() {
        return repository.findAll().stream()
                .filter(item -> !Boolean.FALSE.equals(item.getActivo()))
                .map(ArticuloCatalogo::of).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArticuloCatalogo> listarAdministracion() {
        return repository.findAll().stream().map(ArticuloCatalogo::of).toList();
    }

    @Override
    @Transactional
    public ArticuloCatalogo editarCatalogo(Long id, EditarArticulo datos) {
        var item = id == null ? new ItemInventario() : buscarArticulo(id);
        int ocupados = id == null ? 0 : item.getStockTotal() - item.getStockDisponible();
        if (datos.stock() < ocupados) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hay unidades de inventario que ya están asignadas.");
        }
        if (!datos.imagen().matches("/img/[a-zA-Z0-9 ._-]+")
                && !datos.imagen().matches("data:image/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Imagen no válida.");
        }
        item.setNombre(datos.nombre().trim());
        item.setCategoria(datos.categoria());
        item.setDescripcion(datos.descripcion().trim());
        item.setImagen(datos.imagen());
        item.setIdRecintoForaneo(datos.idRecinto());
        item.setStockTotal(datos.stock());
        item.setStockDisponible(datos.stock() - ocupados);
        item.setPrecioArriendo(datos.precio().doubleValue());
        return ArticuloCatalogo.of(repository.save(item));
    }

    @Override
    @Transactional
    public ArticuloCatalogo cambiarPublicacion(Long id, boolean activo) {
        var item = buscarArticulo(id);
        item.setActivo(activo);
        return ArticuloCatalogo.of(item);
    }

    private ItemInventario buscarArticulo(Long id) {
        return repository.findByIdWithLock(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "El implemento no existe."));
    }

    @Override
    public List<ItemInventario> listarPorRecinto(Long idRecinto) {
        log.info("Consultando inventario asociado al recinto deportivo ID: {}", idRecinto);
        return repository.findByIdRecintoForaneo(idRecinto);
    }

    @Override
    public ItemInventario guardarItem(ItemInventario item) {
        log.info("Registrando nuevo implemento municipal en los catálogos: {}", item.getNombre());
        return repository.save(item);
    }

    @Override
    @Transactional
    public ResultadoArriendoDTO alquilarItems(List<SolicitudArriendoDTO> solicitudes) {
        log.info("Iniciando solicitud transaccional de arriendo en lote. Cantidad de artículos a evaluar: {}", solicitudes.size());
        Double costoTotalExtra = 0.0;

        for (SolicitudArriendoDTO solicitud : solicitudes) {
            log.debug("Aplicando Pessimistic Lock (WRITE) para asegurar consistencia en Item ID: {}", solicitud.getIdItem());
            
            ItemInventario item = repository.findByIdWithLock(solicitud.getIdItem())
                    .orElseThrow(() -> {
                        log.error("Fallo crítico de arriendo: Artículo no encontrado con ID: {}", solicitud.getIdItem());
                        return new StockInsuficienteException("Artículo no encontrado con ID: " + solicitud.getIdItem());
                    });

            if (item.getStockDisponible() < solicitud.getCantidad()) {
                log.warn("Quiebre de stock detectado para '{}'. Disponibles: {}, Solicitados: {}", 
                        item.getNombre(), item.getStockDisponible(), solicitud.getCantidad());
                throw new StockInsuficienteException("Stock insuficiente para: " + item.getNombre() + 
                        ". Disponible: " + item.getStockDisponible() + ", Solicitado: " + solicitud.getCantidad());
            }

            int stockAnterior = item.getStockDisponible();
            item.setStockDisponible(stockAnterior - solicitud.getCantidad());
            costoTotalExtra += item.getPrecioArriendo() * solicitud.getCantidad();
            
            repository.save(item);
            log.info("Descuento de stock exitoso para '{}' (ID {}). Stock anterior: {} -> Nuevo Stock: {}", 
                    item.getNombre(), item.getIdItem(), stockAnterior, item.getStockDisponible());
        }

        log.info("Transacción de arriendo concluida con éxito. Costo total agregado: ${}", costoTotalExtra);
        return new ResultadoArriendoDTO(true, costoTotalExtra, "Reserva de inventario exitosa.");
    }

    @Override
    @Transactional
    public void liberarItems(List<SolicitudArriendoDTO> devoluciones) {
        log.info("Procesando lote de liberación/devolución de stock. Cantidad de ítems: {}", devoluciones.size());
        
        for (SolicitudArriendoDTO devolucion : devoluciones) {
            repository.findByIdWithLock(devolucion.getIdItem()).ifPresentOrElse(item -> {
                int nuevoStock = item.getStockDisponible() + devolucion.getCantidad();
                
                if (nuevoStock <= item.getStockTotal()) {
                    int stockAnterior = item.getStockDisponible();
                    item.setStockDisponible(nuevoStock);
                    repository.save(item);
                    log.info("Stock incrementado por devolución para '{}' (ID {}). {} -> {}", 
                            item.getNombre(), item.getIdItem(), stockAnterior, item.getStockDisponible());
                } else {
                    log.warn("Intento anómalo de devolución para ID {}: El stock final calculado ({}) superaría el stock total permitido ({})", 
                            item.getIdItem(), nuevoStock, item.getStockTotal());
                }
            }, () -> log.error("No se pudo restituir stock. El artículo con ID {} no existe en los registros.", devolucion.getIdItem()));
        }
    }
}