package pe.sgp.cotizaciones.validation;

import java.text.Normalizer;

/** Reglas de validación de los textos de una cotización. Se revisan aquí aunque el formulario ya las revise,
 *  porque la API del Gateway se puede llamar sin pasar por la pantalla (copia de las de ms-frontend). */
public final class Reglas {

    private Reglas() { }

    /** Descripción de un ítem: letras, números, espacios y . , ; : ( ) # ° / % + - ' (3 a 120 caracteres). Sin < >. */
    public static final String DESCRIPCION_ITEM =
            "^[A-Za-z0-9ÁÉÍÓÚÜÑáéíóúüñ][A-Za-z0-9ÁÉÍÓÚÜÑáéíóúüñ .,;:()#°/%+\\-']{2,119}$";
    public static final String MSG_DESCRIPCION_ITEM =
            "La descripción admite letras, números, espacios y . , ; : ( ) # ° / % + - ' (3 a 120 caracteres).";

    /** Unidad de medida: letras, números, punto, barra y espacio (por ejemplo m, m2, und, kg, gl, h, "global"). */
    public static final String UNIDAD = "^[A-Za-z0-9ÁÉÍÓÚÜÑáéíóúüñ./ ]{1,20}$";
    public static final String MSG_UNIDAD = "La unidad admite letras, números, punto y barra (1 a 20 caracteres).";

    /** Texto libre (alcance, exclusiones, condiciones, forma de pago): sin los símbolos < y >. */
    public static final String TEXTO_LIBRE = "^[^<>]*$";
    public static final String MSG_TEXTO_LIBRE = "El texto no puede contener los símbolos < ni >.";

    /** Motivo de un rechazo: opcional, sin < >. */
    public static final String MSG_MOTIVO = "El motivo no puede superar 300 caracteres ni contener < >.";

    /** Normaliza texto libre: Unicode NFC, caracteres de control fuera, espacios repetidos colapsados y recortado. */
    public static String limpiar(String s) {
        if (s == null) return null;
        return Normalizer.normalize(s, Normalizer.Form.NFC)
                .replaceAll("\\p{Cntrl}", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
