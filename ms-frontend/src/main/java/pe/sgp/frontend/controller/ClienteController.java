package pe.sgp.frontend.controller;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.sgp.frontend.client.ClienteClient;
import pe.sgp.frontend.client.CotizacionClient;
import pe.sgp.frontend.client.SolicitudClient;
import pe.sgp.frontend.dto.ClienteDTO;
import pe.sgp.frontend.dto.ClienteEdicionForm;
import pe.sgp.frontend.dto.ClienteForm;
import pe.sgp.frontend.dto.CotizacionDTO;
import pe.sgp.frontend.dto.SolicitudDTO;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
public class ClienteController {

    private final ClienteClient clienteClient;
    private final SolicitudClient solicitudClient;
    private final CotizacionClient cotizacionClient;

    public ClienteController(ClienteClient clienteClient, SolicitudClient solicitudClient, CotizacionClient cotizacionClient) {
        this.clienteClient = clienteClient;
        this.solicitudClient = solicitudClient;
        this.cotizacionClient = cotizacionClient;
    }

    @GetMapping("/panel/clientes")
    public String listar(Model model) {
        model.addAttribute("clientes", clienteClient.listar());
        return "panel/clientes";
    }

    // ------------------------------------------------------------------ nuevo

    @GetMapping("/panel/clientes/nuevo")
    public String nuevo(Model model) {
        model.addAttribute("cliente", new ClienteForm());
        formulario(model, "Nuevo cliente", "/panel/clientes", true, null);
        return "panel/cliente-form";
    }

    @PostMapping("/panel/clientes")
    public String guardar(@Valid @ModelAttribute("cliente") ClienteForm form, BindingResult errores, Model model) {
        if (!errores.hasErrors()) {
            try {
                clienteClient.crear(form);
                return "redirect:/panel/clientes";
            } catch (HttpClientErrorException.Conflict e) {
                marcarDuplicado(e, errores);
            } catch (HttpClientErrorException.BadRequest e) {
                ApiErrores.aplicar(e, errores);
            }
        }
        formulario(model, "Nuevo cliente", "/panel/clientes", true, null);
        return "panel/cliente-form";
    }

    // ------------------------------------------------------------------ ver (datos + historial)

    /** Ficha del cliente: sus datos y, debajo, su historial: las solicitudes que ha hecho y las cotizaciones de esas solicitudes. */
    @GetMapping("/panel/clientes/{id}")
    public String ver(@PathVariable Long id, Model model) {
        ClienteDTO cliente = clienteClient.obtener(id);          // 404 si no existe: lo muestra la pantalla de "no encontramos"
        List<SolicitudDTO> solicitudes = solicitudClient.deCliente(id);
        model.addAttribute("c", cliente);
        model.addAttribute("solicitudes", solicitudes);
        model.addAttribute("cotizaciones", cotizacionesDe(solicitudes));
        return "panel/cliente-detalle";
    }

    /** Las cotizaciones se piden a otro servicio: si no responde, la ficha se muestra igual, sin esa tabla. */
    private List<CotizacionDTO> cotizacionesDe(List<SolicitudDTO> solicitudes) {
        if (solicitudes.isEmpty()) return List.of();
        Set<Long> ids = solicitudes.stream().map(SolicitudDTO::id).collect(Collectors.toSet());
        try {
            return cotizacionClient.listar(null, null, true).stream().filter(q -> ids.contains(q.solicitudId())).toList();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    // ------------------------------------------------------------------ editar

    @GetMapping("/panel/clientes/{id}/editar")
    public String editar(@PathVariable Long id, Model model) {
        ClienteDTO c = clienteClient.obtener(id);
        ClienteEdicionForm form = new ClienteEdicionForm();
        form.setDni(c.dni());
        form.setNombre(c.nombre());
        form.setTelefono(c.telefono());
        form.setCorreo(c.correo());
        form.setDireccion(c.direccion());
        form.setDistrito(c.distrito());
        model.addAttribute("cliente", form);
        formulario(model, "Editar datos", "/panel/clientes/" + id, false, c);
        return "panel/cliente-form";
    }

    @PostMapping("/panel/clientes/{id}")
    public String guardarEdicion(@PathVariable Long id, @Valid @ModelAttribute("cliente") ClienteEdicionForm form,
                                 BindingResult errores, Model model, RedirectAttributes flash) {
        if (!errores.hasErrors()) {
            try {
                clienteClient.editar(id, form);
                flash.addFlashAttribute("ok", "Los datos del cliente se guardaron.");
                return "redirect:/panel/clientes/" + id;
            } catch (HttpClientErrorException.Conflict e) {
                marcarDuplicado(e, errores);
            } catch (HttpClientErrorException.BadRequest e) {
                // por ejemplo, intentar quitar un DNI que ya existía: ms-clientes redacta el motivo y se muestra junto al DNI
                String motivo = ApiErrores.mensaje(e);
                if (motivo.contains("DNI")) {
                    errores.rejectValue("dni", "api", motivo);
                } else {
                    ApiErrores.aplicar(e, errores);
                }
            }
        }
        formulario(model, "Editar datos", "/panel/clientes/" + id, false, clienteClient.obtener(id));
        return "panel/cliente-form";
    }

    // ------------------------------------------------------------------ eliminar (solo Administrador)

    /** Borra al cliente solo si no tiene solicitudes. Si las tiene, no se borra y se explica por qué. */
    @PostMapping("/panel/clientes/{id}/eliminar")
    public String eliminar(@PathVariable Long id, RedirectAttributes flash) {
        try {
            clienteClient.eliminar(id);
            flash.addFlashAttribute("ok", "El cliente se eliminó.");
            return "redirect:/panel/clientes";
        } catch (HttpClientErrorException.Conflict | HttpClientErrorException.BadRequest e) {
            flash.addFlashAttribute("error", ApiErrores.mensaje(e));
            return "redirect:/panel/clientes/" + id;
        }
    }

    // ------------------------------------------------------------------ apoyo

    private static void formulario(Model model, String titulo, String accion, boolean dniObligatorio, ClienteDTO editando) {
        model.addAttribute("titulo", titulo);
        model.addAttribute("accion", accion);
        model.addAttribute("dniObligatorio", dniObligatorio);
        model.addAttribute("editando", editando);
    }

    /** ms-clientes redacta el motivo: si choca el DNI el aviso va en el campo DNI, si no, en el teléfono. */
    private static void marcarDuplicado(HttpClientErrorException e, BindingResult errores) {
        String motivo = ApiErrores.mensaje(e);
        if (motivo.contains("DNI")) {
            errores.rejectValue("dni", "duplicado", "Esta persona ya está registrada: ya existe un cliente con ese DNI.");
        } else {
            errores.rejectValue("telefono", "duplicado", "Ya existe un cliente con ese teléfono");
        }
    }
}
