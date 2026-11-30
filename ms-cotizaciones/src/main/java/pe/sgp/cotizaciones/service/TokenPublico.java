package pe.sgp.cotizaciones.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

/** Código del enlace público de una cotización: 256 bits aleatorios (32 bytes) en Base64 "seguro para URL"
 *  (43 caracteres). Es imposible de adivinar probando; por eso NO se usa el número COT-000123 en el enlace. */
public final class TokenPublico {

    private TokenPublico() { }

    private static final SecureRandom ALEATORIO = new SecureRandom();
    private static final Pattern FORMATO = Pattern.compile("[A-Za-z0-9_-]{43}");

    public static String generar() {
        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** true si el texto tiene la forma de un código válido (descarta basura antes de consultar la base de datos). */
    public static boolean tieneFormatoValido(String token) {
        return token != null && FORMATO.matcher(token).matches();
    }
}
