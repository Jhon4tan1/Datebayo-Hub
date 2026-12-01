/* DATEBAYO · comportamientos de interfaz (sin dependencias) */
(function () {
    'use strict';

    // ---- Tema claro / oscuro (se guarda en el navegador) ----
    document.addEventListener('click', function (ev) {
        var t = ev.target.closest('[data-db-theme-toggle]');
        if (!t) return;
        var next = document.documentElement.getAttribute('data-bs-theme') === 'dark' ? 'light' : 'dark';
        document.documentElement.setAttribute('data-bs-theme', next);
        try { localStorage.setItem('db-theme', next); } catch (e) { }
    });

    // ---- Copiar credenciales al portapapeles ----
    document.addEventListener('click', function (ev) {
        var b = ev.target.closest('[data-copy]');
        if (!b) return;
        ev.preventDefault();
        var text = b.getAttribute('data-copy');
        var done = function () {
            var icon = b.querySelector('i');
            if (!icon) return;
            var old = icon.className;
            icon.className = 'fa-solid fa-check';
            setTimeout(function () { icon.className = old; }, 1400);
        };
        if (navigator.clipboard && window.isSecureContext) {
            navigator.clipboard.writeText(text).then(done);
        } else { // http://localhost sin contexto seguro
            var ta = document.createElement('textarea');
            ta.value = text; document.body.appendChild(ta); ta.select();
            try { document.execCommand('copy'); done(); } catch (e) { }
            document.body.removeChild(ta);
        }
    });

    // ---- Vista previa del comprobante de pago ----
    document.addEventListener('change', function (ev) {
        var input = ev.target;
        if (!input.matches || !input.matches('[data-voucher-input]')) return;
        var preview = document.querySelector('[data-voucher-preview]');
        var file = input.files && input.files[0];
        if (!preview) return;
        if (file && file.type.indexOf('image/') === 0) {
            preview.src = URL.createObjectURL(file);
            preview.style.display = 'block';
        } else {
            preview.style.display = 'none';
        }
    });

    // ---- Confirmación antes de acciones destructivas: <a data-confirm="texto"> / onclick usa db.confirm ----
    window.dbConfirm = function (msg) { return window.confirm(msg); };
})();
