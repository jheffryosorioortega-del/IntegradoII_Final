package pe.sgp.frontend.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import pe.sgp.frontend.client.CotizacionClient;

/** Página que abre el CLIENTE con el enlace que recibió (no requiere iniciar sesión).
 *  El acceso lo da el código secreto de la URL; la página es de solo lectura (la aprobación la registra el Coordinador),
 *  no se indexa en buscadores y no se guarda en caché. */
@Controller
public class CotizacionPublicaController {

    private final CotizacionClient cotizaciones;

    public CotizacionPublicaController(CotizacionClient cotizaciones) {
        this.cotizaciones = cotizaciones;
    }

    @GetMapping("/cotizacion/{token}")
    public String ver(@PathVariable String token, Model model, HttpServletResponse respuesta) {
        respuesta.setHeader("X-Robots-Tag", "noindex, nofollow, noarchive");
        // Un código inexistente o mal formado hace que el servicio responda 404 (pantalla "No encontramos lo que buscas").
        model.addAttribute("c", cotizaciones.publica(token));
        return "portal/cotizacion";
    }
}
