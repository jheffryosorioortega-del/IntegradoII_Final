package pe.sgp.frontend.controller;

import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.sgp.frontend.client.CotizacionClient;
import pe.sgp.frontend.client.SolicitudClient;
import pe.sgp.frontend.dto.CotizacionDTO;
import pe.sgp.frontend.dto.CotizacionForm;
import pe.sgp.frontend.dto.ItemForm;
import pe.sgp.frontend.dto.SolicitudDTO;
import pe.sgp.frontend.model.CanalEnvio;
import pe.sgp.frontend.model.EstadoCotizacion;
import pe.sgp.frontend.model.TipoItem;
import pe.sgp.frontend.util.EnlacesCotizacion;
import pe.sgp.frontend.util.Formato;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** Pantallas internas de cotizaciones (Administrador y Coordinador). Todo el cálculo y las reglas
 *  viven en ms-cotizaciones; aquí solo se arma la pantalla y se traducen los avisos. */
@Controller
public class CotizacionController {

    private final CotizacionClient cotizaciones;
    private final SolicitudClient solicitudes;
    private final Formato formato;
    private final String urlPublica;

    public CotizacionController(CotizacionClient cotizaciones, SolicitudClient solicitudes, Formato formato,
                                @Value("${sgp.url-publica}") String urlPublica) {
        this.cotizaciones = cotizaciones;
        this.solicitudes = solicitudes;
        this.formato = formato;
        this.urlPublica = urlPublica;
    }

    // ------------------------------------------------------------------ listado

    @GetMapping("/panel/cotizaciones")
    public String listar(@RequestParam(required = false) EstadoCotizacion estado,
                         @RequestParam(required = false) Long solicitudId,
                         @RequestParam(defaultValue = "false") boolean historial,
                         Model model) {
        model.addAttribute("cotizaciones", cotizaciones.listar(solicitudId, estado, historial));
        model.addAttribute("estados", EstadoCotizacion.values());
        model.addAttribute("filtro", estado);
        model.addAttribute("solicitudId", solicitudId);
        model.addAttribute("historial", historial);
        return "panel/cotizaciones";
    }

    // ------------------------------------------------------------------ crear

    @GetMapping("/panel/cotizaciones/nueva")
    public String nueva(@RequestParam Long solicitudId, Model model, RedirectAttributes flash) {
        SolicitudDTO s = solicitudes.obtener(solicitudId);
        if (!s.estado().isCotizable()) {
            flash.addFlashAttribute("error", "La solicitud " + s.codigo() + " está en estado «"
                    + s.estado().getEtiqueta() + "» y ya no admite cotizaciones nuevas.");
            return "redirect:/panel/solicitudes";
        }
        // Si ya hay una cotización en curso para esa solicitud, se abre esa en lugar de crear otra.
        Optional<CotizacionDTO> enCurso = cotizaciones.listar(solicitudId, null, false).stream()
                .filter(c -> c.estado() == EstadoCotizacion.BORRADOR || c.estado() == EstadoCotizacion.ENVIADA
                        || c.estado() == EstadoCotizacion.APROBADA)
                .findFirst();
        if (enCurso.isPresent()) {
            flash.addFlashAttribute("ok", "Esta solicitud ya tiene la cotización " + enCurso.get().numero() + ".");
            return "redirect:/panel/cotizaciones/" + enCurso.get().id();
        }
        CotizacionForm form = new CotizacionForm();
        form.setSolicitudId(solicitudId);
        form.setFormaPago("Saldo contra entrega del trabajo terminado.");
        form.getItems().add(new ItemForm());
        model.addAttribute("form", form);
        cargarFormulario(model, s, null, "/panel/cotizaciones");
        return "panel/cotizacion-form";
    }

    @PostMapping("/panel/cotizaciones")
    public String crear(@Valid @ModelAttribute("form") CotizacionForm form, BindingResult errores, Model model) {
        if (!errores.hasErrors()) {
            try {
                return "redirect:/panel/cotizaciones/" + cotizaciones.crear(form).id();
            } catch (HttpClientErrorException.BadRequest e) {
                ApiErrores.aplicar(e, errores);
            } catch (HttpClientErrorException.Conflict e) {
                errores.reject("api", ApiErrores.mensaje(e, "No se pudo crear la cotización."));
            }
        }
        cargarFormulario(model, solicitudSegura(form.getSolicitudId()), null, "/panel/cotizaciones");
        return "panel/cotizacion-form";
    }

    // ------------------------------------------------------------------ editar (solo borradores)

    @GetMapping("/panel/cotizaciones/{id}/editar")
    public String editar(@PathVariable Long id, Model model, RedirectAttributes flash) {
        CotizacionDTO c = cotizaciones.obtener(id);
        if (!c.esEditable()) {
            flash.addFlashAttribute("error", "Solo se puede editar un borrador. Crea una nueva versión para cambiar una cotización enviada.");
            return "redirect:/panel/cotizaciones/" + id;
        }
        model.addAttribute("form", aFormulario(c));
        cargarFormulario(model, solicitudSegura(c.solicitudId()), c, "/panel/cotizaciones/" + id);
        return "panel/cotizacion-form";
    }

    @PostMapping("/panel/cotizaciones/{id}")
    public String guardar(@PathVariable Long id, @Valid @ModelAttribute("form") CotizacionForm form,
                          BindingResult errores, Model model, RedirectAttributes flash) {
        if (!errores.hasErrors()) {
            try {
                cotizaciones.editar(id, form);
                flash.addFlashAttribute("ok", "Cambios guardados.");
                return "redirect:/panel/cotizaciones/" + id;
            } catch (HttpClientErrorException.BadRequest e) {
                ApiErrores.aplicar(e, errores);
            } catch (HttpClientErrorException.Conflict e) {
                errores.reject("api", ApiErrores.mensaje(e, "No se pudo guardar la cotización."));
            }
        }
        CotizacionDTO c = cotizaciones.obtener(id);
        cargarFormulario(model, solicitudSegura(c.solicitudId()), c, "/panel/cotizaciones/" + id);
        return "panel/cotizacion-form";
    }

    // ------------------------------------------------------------------ detalle

    @GetMapping("/panel/cotizaciones/{id}")
    public String detalle(@PathVariable Long id, Model model) {
        CotizacionDTO c = cotizaciones.obtener(id);
        model.addAttribute("c", c);
        model.addAttribute("versiones", cotizaciones.versiones(id));
        model.addAttribute("canales", CanalEnvio.values());
        if (c.esVigente() && c.tokenPublico() != null) {
            String enlace = EnlacesCotizacion.enlacePublico(urlPublica, c.tokenPublico());
            String mensaje = EnlacesCotizacion.mensaje(c.clienteNombre(), c.numero(), c.total(), c.fechaVencimiento(), enlace, formato);
            model.addAttribute("enlacePublico", enlace);
            model.addAttribute("mensajeCliente", mensaje);
            model.addAttribute("whatsappUrl", EnlacesCotizacion.whatsapp(c.clienteTelefono(), mensaje).orElse(null));
        }
        return "panel/cotizacion";
    }

    // ------------------------------------------------------------------ acciones sobre una cotización

    @PostMapping("/panel/cotizaciones/{id}/enviar")
    public String enviar(@PathVariable Long id, @RequestParam CanalEnvio canal, RedirectAttributes flash) {
        return accion(id, flash, "Cotización lista para el cliente. Compártela con los botones de abajo.",
                () -> cotizaciones.enviar(id, canal));
    }

    @PostMapping("/panel/cotizaciones/{id}/aprobar")
    public String aprobar(@PathVariable Long id, RedirectAttributes flash) {
        return accion(id, flash, "Cotización aprobada. La solicitud pasó a «Aprobada».", () -> cotizaciones.aprobar(id));
    }

    @PostMapping("/panel/cotizaciones/{id}/rechazar")
    public String rechazar(@PathVariable Long id, @RequestParam(required = false) String motivo, RedirectAttributes flash) {
        return accion(id, flash, "Cotización marcada como rechazada.", () -> cotizaciones.rechazar(id, motivo));
    }

    @PostMapping("/panel/cotizaciones/{id}/sincronizar")
    public String sincronizar(@PathVariable Long id, RedirectAttributes flash) {
        return accion(id, flash, "Sincronización con Solicitudes completada.", () -> cotizaciones.sincronizar(id));
    }

    /** Crea la versión siguiente (borrador copiado de la actual) y abre esa versión nueva. */
    @PostMapping("/panel/cotizaciones/{id}/nueva-version")
    public String nuevaVersion(@PathVariable Long id, RedirectAttributes flash) {
        try {
            CotizacionDTO nueva = cotizaciones.nuevaVersion(id);
            flash.addFlashAttribute("ok", "Se creó la versión " + nueva.numero() + ". Corrige lo necesario y envíala.");
            return "redirect:/panel/cotizaciones/" + nueva.id();
        } catch (HttpClientErrorException.Conflict | HttpClientErrorException.BadRequest e) {
            flash.addFlashAttribute("error", ApiErrores.mensaje(e, "No se pudo crear la nueva versión."));
            return "redirect:/panel/cotizaciones/" + id;
        }
    }

    private String accion(Long id, RedirectAttributes flash, String exito, Supplier<CotizacionDTO> llamada) {
        try {
            CotizacionDTO c = llamada.get();
            flash.addFlashAttribute("ok", exito);
            if (c.syncPendiente()) {
                flash.addFlashAttribute("error", "La cotización se guardó, pero la solicitud todavía no se actualizó "
                        + "(Solicitudes no respondió). Usa «Reintentar sincronización».");
            }
        } catch (HttpClientErrorException.Conflict | HttpClientErrorException.BadRequest e) {
            flash.addFlashAttribute("error", ApiErrores.mensaje(e, "No se pudo completar la acción."));
        }
        return "redirect:/panel/cotizaciones/" + id;
    }

    // ------------------------------------------------------------------ apoyo

    private void cargarFormulario(Model model, SolicitudDTO solicitud, CotizacionDTO editando, String accion) {
        model.addAttribute("solicitud", solicitud);
        model.addAttribute("editando", editando);
        model.addAttribute("accion", accion);
        model.addAttribute("tipos", TipoItem.values());
    }

    /** La solicitud solo se usa para mostrar el encabezado; si no se puede leer, el formulario igual se muestra. */
    private SolicitudDTO solicitudSegura(Long id) {
        if (id == null) return null;
        try {
            return solicitudes.obtener(id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static CotizacionForm aFormulario(CotizacionDTO c) {
        CotizacionForm f = new CotizacionForm();
        f.setSolicitudId(c.solicitudId());
        f.setAlcance(c.alcance());
        f.setExclusiones(c.exclusiones());
        f.setCondiciones(c.condiciones());
        f.setFormaPago(c.formaPago());
        f.setAdelantoPorcentaje(c.adelantoPorcentaje());
        List<ItemForm> filas = c.items().stream().map(i -> {
            ItemForm it = new ItemForm();
            it.setTipo(i.tipo());
            it.setDescripcion(i.descripcion());
            it.setCantidad(i.cantidad());
            it.setUnidad(i.unidad());
            it.setPrecioUnitario(i.precioUnitario());
            return it;
        }).toList();
        f.setItems(new java.util.ArrayList<>(filas));
        return f;
    }
}
