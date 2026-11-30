package pe.sgp.frontend.controller;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.sgp.frontend.client.ClienteClient;
import pe.sgp.frontend.client.SolicitudClient;
import pe.sgp.frontend.dto.ClienteDTO;
import pe.sgp.frontend.dto.SolicitudDTO;
import pe.sgp.frontend.dto.SolicitudPublicaForm;
import pe.sgp.frontend.model.CategoriaServicio;
import pe.sgp.frontend.model.Urgencia;

import java.util.List;

/** "Agregar solicitud" desde el panel (Administrador y Coordinador): para cuando el cliente llama, escribe por WhatsApp o va en persona
 *  y quien lo atiende registra la solicitud por él. Usa EXACTAMENTE el mismo formulario y las mismas reglas que el portal público
 *  (DNI único, empresa con RUC, fotos...) y el mismo servicio ms-solicitudes; la diferencia es que en el historial figura quién la agregó
 *  y que no le aplican los frenos por IP del portal (es personal interno, con sesión). */
@Controller
public class SolicitudNuevaController {

    private static final Logger LOG = LoggerFactory.getLogger(SolicitudNuevaController.class);

    private final SolicitudClient solicitudClient;
    private final ClienteClient clienteClient;

    public SolicitudNuevaController(SolicitudClient solicitudClient, ClienteClient clienteClient) {
        this.solicitudClient = solicitudClient;
        this.clienteClient = clienteClient;
    }

    /** Con {@code clienteId}, el formulario viene con los datos de ese cliente ya escritos (solo falta el servicio y el problema). */
    @GetMapping("/panel/solicitudes/nueva")
    public String nueva(@RequestParam(required = false) Long clienteId, Model model) {
        SolicitudPublicaForm form = new SolicitudPublicaForm();
        List<ClienteDTO> clientes = clientesSeguros();
        ClienteDTO elegido = clienteId == null ? null
                : clientes.stream().filter(c -> clienteId.equals(c.id())).findFirst().orElse(null);
        if (elegido != null) {
            form.setNombre(elegido.nombre());
            form.setTelefono(elegido.telefono());
            form.setCorreo(elegido.correo());
            form.setDireccion(elegido.direccion());
            form.setDistrito(elegido.distrito());
            form.setDni(elegido.dni());
        }
        model.addAttribute("form", form);
        cargar(model, clientes, elegido);
        return "panel/solicitud-nueva";
    }

    @PostMapping("/panel/solicitudes/nueva")
    public String guardar(@Valid @ModelAttribute("form") SolicitudPublicaForm form, BindingResult errores,
                          @RequestParam(name = "fotos", required = false) List<MultipartFile> fotos,
                          Model model, RedirectAttributes flash) {
        List<MultipartFile> adjuntas = fotos == null ? List.of() : fotos.stream().filter(f -> !f.isEmpty()).toList();
        String problemaFotos = PortalController.revisarFotos(adjuntas);
        if (problemaFotos != null) {
            model.addAttribute("errorFotos", problemaFotos);
        } else if (!errores.hasErrors()) {
            try {
                SolicitudDTO s = solicitudClient.registrarDesdePortal(form);   // lleva la sesión: el historial dirá quién la agregó
                String aviso = "Solicitud " + s.codigo() + " registrada.";
                if (!adjuntas.isEmpty()) {
                    try {
                        solicitudClient.subirFotos(s.id(), adjuntas);
                    } catch (Exception e) {
                        LOG.warn("No se pudieron subir las fotos de la solicitud {}", s.codigo(), e);
                        aviso += " Las fotos no se pudieron subir: vuelve a intentarlo desde la ficha.";
                    }
                }
                flash.addFlashAttribute("ok", aviso);
                return "redirect:/panel/solicitudes/" + s.id();
            } catch (HttpClientErrorException.BadRequest e) {
                ApiErrores.aplicar(e, errores);   // el servicio rechazó algo que la pantalla dejó pasar: va junto a su campo
            }
        }
        cargar(model, clientesSeguros(), null);
        return "panel/solicitud-nueva";
    }

    private void cargar(Model model, List<ClienteDTO> clientes, ClienteDTO elegido) {
        model.addAttribute("categorias", CategoriaServicio.values());
        model.addAttribute("urgencias", Urgencia.values());
        model.addAttribute("clientes", clientes);
        model.addAttribute("clienteElegido", elegido);
    }

    /** La lista de clientes solo ayuda a rellenar el formulario: si no se puede leer, el formulario igual funciona. */
    private List<ClienteDTO> clientesSeguros() {
        try {
            return clienteClient.listar();
        } catch (RuntimeException e) {
            return List.of();
        }
    }
}