package pe.sgp.cotizaciones.dto;

import jakarta.validation.constraints.NotNull;
import pe.sgp.cotizaciones.model.CanalEnvio;

public class EnvioRequest {

    @NotNull(message = "Indica por qué canal se envía")
    private CanalEnvio canal;

    public CanalEnvio getCanal() { return canal; }
    public void setCanal(CanalEnvio canal) { this.canal = canal; }
}
