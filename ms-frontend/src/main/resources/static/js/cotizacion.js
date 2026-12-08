/* ===================================================================
   Cotizaciones (pantallas internas y página del cliente)
   - Formulario: agregar / quitar ítems y totales en vivo.
       Los montos se calculan en CENTAVOS ENTEROS (nunca con decimales flotantes) con el mismo redondeo que el
       servidor. Es solo una vista previa: el valor oficial lo calcula siempre ms-cotizaciones al guardar.
   - Cuenta regresiva de la vigencia (data-minutos).
   - Copiar enlace (data-copiar), imprimir (data-imprimir) y confirmaciones (form[data-confirmar]).
   =================================================================== */
(function () {
    'use strict';

    // ---------- Formato de montos: 1234.5 centavos -> "S/ 1,234.50" ----------
    function soles(centavos) {
        var neg = centavos < 0, c = Math.abs(centavos);
        var enteros = Math.floor(c / 100), dec = ('0' + (c % 100)).slice(-2);
        return (neg ? '-' : '') + 'S/ ' + String(enteros).replace(/\B(?=(\d{3})+(?!\d))/g, ',') + '.' + dec;
    }

    /** "12.5" -> 1250 (centavos); vacío o inválido -> 0. Admite hasta 2 decimales. */
    function aCentavos(texto) {
        var t = (texto || '').trim();
        if (!/^\d{0,9}(\.\d{0,2})?$/.test(t) || t === '' || t === '.') return 0;
        var p = t.split('.');
        return parseInt(p[0] || '0', 10) * 100 + parseInt(((p[1] || '') + '00').slice(0, 2), 10);
    }

    /** cantidad (centésimas) x precio (centavos) / 100, redondeado hacia arriba en .5 (igual que HALF_UP del servidor). */
    function subtotal(cantidad, precio) {
        return Math.floor((cantidad * precio + 50) / 100);
    }

    // ---------- Cuenta regresiva ----------
    function plazo(min) {
        if (min <= 0) return 'Vencida';
        var d = Math.floor(min / 1440), h = Math.floor((min % 1440) / 60), m = min % 60;
        if (d > 0) return d + ' d ' + h + ' h ' + m + ' min';
        if (h > 0) return h + ' h ' + m + ' min';
        return m + ' min';
    }
    var contadores = document.querySelectorAll('[data-minutos]');
    if (contadores.length) {
        var inicio = Date.now();
        var pintar = function () {
            var pasados = Math.floor((Date.now() - inicio) / 60000);
            contadores.forEach(function (el) {
                var base = parseInt(el.getAttribute('data-minutos'), 10);
                if (isNaN(base)) return;
                el.textContent = plazo(base - pasados);
            });
        };
        setInterval(pintar, 30000);
    }

    // ---------- Copiar enlace ----------
    document.querySelectorAll('[data-copiar]').forEach(function (boton) {
        boton.addEventListener('click', function () {
            var campo = document.querySelector(boton.getAttribute('data-copiar'));
            if (!campo) return;
            var original = boton.innerHTML;
            function listo() {
                boton.innerHTML = '<i class="bi bi-check2 me-1"></i>Copiado';
                setTimeout(function () { boton.innerHTML = original; }, 1800);
            }
            campo.select();
            if (navigator.clipboard && window.isSecureContext) {
                navigator.clipboard.writeText(campo.value).then(listo, function () { document.execCommand('copy'); listo(); });
            } else {
                document.execCommand('copy');
                listo();
            }
        });
    });

    // ---------- Imprimir ----------
    document.querySelectorAll('[data-imprimir]').forEach(function (b) {
        b.addEventListener('click', function () { window.print(); });
    });

    // ---------- Confirmaciones antes de enviar un formulario ----------
    document.querySelectorAll('form[data-confirmar]').forEach(function (f) {
        f.addEventListener('submit', function (e) {
            if (!window.confirm(f.getAttribute('data-confirmar'))) e.preventDefault();
        });
    });

    // ====================================================================
    // Formulario de cotización
    // ====================================================================
    var form = document.querySelector('form[data-cotizacion]');
    if (!form) return;

    var contenedor = document.getElementById('filas');
    var plantilla = document.getElementById('plantillaFila');
    var MAX_FILAS = 50;

    function filas() { return contenedor.querySelectorAll('[data-fila]'); }

    /** Numera de nuevo los campos (items[0], items[1]...) para que el servidor reciba una lista sin huecos. */
    function renumerar() {
        filas().forEach(function (fila, i) {
            fila.querySelectorAll('[data-campo]').forEach(function (campo) {
                var c = campo.getAttribute('data-campo');
                campo.name = 'items[' + i + '].' + c;
                campo.id = 'item-' + i + '-' + c;
            });
            aplicarTipo(fila);
        });
        var unica = filas().length === 1;
        contenedor.querySelectorAll('[data-quitar-fila]').forEach(function (b) { b.disabled = unica; });
        var agregar = form.querySelector('[data-agregar-fila]');
        if (agregar) agregar.disabled = filas().length >= MAX_FILAS;
    }

    function campo(fila, nombre) { return fila.querySelector('[data-campo="' + nombre + '"]'); }

    /** Un SERVICIO (mano de obra) no lleva cantidad ni precio unitario: solo un monto. Se ocultan esos dos campos y se
     *  desactivan (un campo desactivado no se envía ni se valida); el campo de precio pasa a llamarse «Monto». */
    function aplicarTipo(fila) {
        var servicio = campo(fila, 'tipo').value === 'MANO_DE_OBRA';
        fila.classList.toggle('es-servicio', servicio);
        fila.querySelectorAll('[data-solo-material]').forEach(function (col) {
            col.hidden = servicio;
            col.querySelectorAll('input').forEach(function (inp) { inp.disabled = servicio; });
        });
        var desc = fila.querySelector('[data-col-desc]');
        if (desc) { desc.classList.toggle('col-md-6', servicio); desc.classList.toggle('col-md-3', !servicio); }
        var etiqueta = fila.querySelector('[data-etiqueta-precio]');
        if (etiqueta) etiqueta.textContent = servicio ? 'Monto del servicio (S/)' : 'Precio unitario (S/)';
        var precio = campo(fila, 'precioUnitario');
        if (precio) precio.setAttribute('aria-label', servicio ? 'Monto del servicio en soles' : 'Precio unitario en soles');
    }

    function recalcular() {
        var mat = 0, mano = 0;
        filas().forEach(function (fila) {
            var servicio = campo(fila, 'tipo').value === 'MANO_DE_OBRA';
            var precio = aCentavos(campo(fila, 'precioUnitario').value);
            // servicio: el subtotal ES el monto; material: cantidad × precio unitario
            var cant = servicio ? 100 : aCentavos(campo(fila, 'cantidad').value);
            var sub = servicio ? precio : subtotal(cant, precio);
            fila.querySelector('[data-subtotal]').textContent = soles(sub);
            if (servicio) mano += sub; else mat += sub;

            // La cantidad de un material debe ser mayor que cero (el patrón por sí solo aceptaría "0").
            var c = campo(fila, 'cantidad');
            c.setCustomValidity(!servicio && c.value !== '' && cant === 0 ? 'La cantidad debe ser mayor que cero.' : '');
        });
        var total = mat + mano;
        // base = total / 1.18 redondeada a centavos (mitad hacia arriba); igv = total - base
        var base = Math.floor((total * 100 * 2 + 118) / (2 * 118));
        var pct = parseInt(document.getElementById('adelantoPorcentaje').value, 10);
        var adelanto = isNaN(pct) ? 0 : Math.floor((total * Math.min(Math.max(pct, 0), 100) * 2 + 100) / 200);
        form.querySelector('[data-total-materiales]').textContent = soles(mat);
        form.querySelector('[data-total-mano]').textContent = soles(mano);
        form.querySelector('[data-total]').textContent = soles(total);
        form.querySelector('[data-base]').textContent = soles(base);
        form.querySelector('[data-igv]').textContent = soles(total - base);
        form.querySelector('[data-adelanto]').textContent = soles(adelanto);
    }

    form.addEventListener('input', recalcular);
    form.addEventListener('change', function (e) {
        // Al cambiar Material <-> Servicio se muestran u ocultan cantidad y precio unitario de ESA fila.
        var el = e.target;
        if (el.getAttribute && el.getAttribute('data-campo') === 'tipo') aplicarTipo(el.closest('[data-fila]'));
        recalcular();
    });

    // Al salir de un campo de dinero, se muestra siempre con 2 decimales (12 -> 12.00).
    form.addEventListener('focusout', function (e) {
        var el = e.target;
        if (el.getAttribute && el.getAttribute('data-campo') === 'precioUnitario' && /^\d+(\.\d{0,2})?$/.test(el.value)) {
            var c = aCentavos(el.value);
            el.value = Math.floor(c / 100) + '.' + ('0' + (c % 100)).slice(-2);
            recalcular();
        }
    });

    form.addEventListener('click', function (e) {
        var quitar = e.target.closest('[data-quitar-fila]');
        if (quitar && filas().length > 1) {
            quitar.closest('[data-fila]').remove();
            renumerar();
            recalcular();
            return;
        }
        var agregar = e.target.closest('[data-agregar-fila]');
        if (agregar && filas().length < MAX_FILAS) {
            var nueva = plantilla.content.firstElementChild.cloneNode(true);
            contenedor.appendChild(nueva);
            if (window.SGPValidacion) window.SGPValidacion.enlazarFiltros(nueva);
            renumerar();
            recalcular();
            var d = campo(nueva, 'descripcion');
            if (d) d.focus();
        }
    });

    renumerar();
    recalcular();
})();
