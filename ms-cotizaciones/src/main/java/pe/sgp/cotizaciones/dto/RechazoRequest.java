package pe.sgp.cotizaciones.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pe.sgp.cotizaciones.validation.Reglas;

/** Motivo opcional del rechazo. */
public class RechazoRequest {

    @Size(max = 300, message = Reglas.MSG_MOTIVO)
    @Pattern(regexp = Reglas.TEXTO_LIBRE, message = Reglas.MSG_MOTIVO)
    private String motivo;

    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = Reglas.limpiar(motivo); }
}
