# Pruebas automatizadas — Etapa 2

La aceptación `src/test/java/com/utp/Stage2DatabaseAcceptanceTest.java` prueba el módulo con datos inventados. Por seguridad, se omite en `mvn clean verify` si no se habilita expresamente y solo acepta esta URL exacta:

`jdbc:postgresql://localhost:5432/datebayo_hub_v3_prueba`

No apunta a `datebayo_hub`, no crea bases ni ejecuta migraciones. PostgreSQL debe estar iniciado y V2, V3 y V4 ya aplicadas a la base de pruebas. Jetty debe estar arriba en `http://localhost:8082/datebayo`.

## Repetir en Windows

Abre una terminal PowerShell para Jetty. La contraseña se lee en memoria de la configuración local existente y no se imprime:

```powershell
$cfg = Join-Path $env:USERPROFILE '.datebayo\config.properties'
$pwLine = Get-Content -LiteralPath $cfg | Where-Object { $_ -match '^datebayo\.db\.password= omitido
if (-not $pwLine) { throw 'Falta datebayo.db.password en la configuración local existente.' }
$env:DATEBAYO_DB_URL = 'jdbc:postgresql://localhost:5432/datebayo_hub_v3_prueba'
$env:DATEBAYO_DB_USER = 'postgres'
$env:DATEBAYO_DB_PASSWORD = omitido
& 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.2\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' '-DskipTests' clean jetty:run
```

En una segunda terminal PowerShell, define las mismas tres variables desde el archivo local de configuración y habilita la prueba:

```powershell
$cfg = Join-Path $env:USERPROFILE '.datebayo\config.properties'
$pwLine = Get-Content -LiteralPath $cfg | Where-Object { $_ -match '^datebayo\.db\.password= omitido
if (-not $pwLine) { throw 'Falta datebayo.db.password en la configuración local existente.' }
$env:DATEBAYO_DB_URL = 'jdbc:postgresql://localhost:5432/datebayo_hub_v3_prueba'
$env:DATEBAYO_DB_USER = 'postgres'
$env:DATEBAYO_DB_PASSWORD = omitido
$env:DATEBAYO_RUN_DB_TESTS = '1'
& 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.2\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' '-Dtest=Stage2DatabaseAcceptanceTest' test
```

Espera el resultado `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`. Detén Jetty con `Ctrl+C`. La prueba elimina sus usuarios, productos, ventas, pagos, cupones y movimientos ficticios en `finally`; después de una interrupción forzada, antes de repetirla revisa los registros `codex.stage2.*@example.invalid` y productos/cupones con prefijo `S2` exclusivamente en la base de pruebas.

La clave AES local está en `%USERPROFILE%\.datebayo\credentials.key`. No se debe copiar al repositorio ni al ZIP; la prueba no muestra su contenido. Si esa clave ya respalda credenciales cifradas, no se debe borrar ni reemplazar.

`mvn clean verify` deja la aceptación de PostgreSQL omitida por diseño cuando no se habilita `DATEBAYO_RUN_DB_TESTS`; la omisión no significa que la aceptación haya fallado.
## Última evidencia ejecutada (28/11/2026)

- `Stage2DatabaseAcceptanceTest`: 1 ejecutada, 1 aprobada, 0 fallidas, 0 errores, 0 omitidas. Comprobó HTTP/JSF y PostgreSQL; incluye inventario digital, cifrado/descifrado ficticio, rechazo de perfiles suspendidos, cupón activo y límites, campañas de porcentaje y monto fijo, borrado/archivo seguro, permisos, cinco locales, imágenes, compra y entrega local.
- Después de la aceptación, `mvn clean verify`: BUILD SUCCESS, 16 pruebas, 15 aprobadas y una integración omitida intencionalmente por no habilitar `DATEBAYO_RUN_DB_TESTS`. La omisión no reemplaza ni invalida el resultado separado de aceptación.
- PostgreSQL final: 52 productos, 8 usuarios, 6 cupones; cero filas ficticias Stage 2 en usuarios, productos, cupones, campañas, ventas y movimientos.
- `mvn -DskipTests clean jetty:run` inició Jetty 12.0.41 en `localhost:8082/datebayo`, con inicialización de Weld, Mojarra y Jersey. Se detuvo ordenadamente para `clean verify`; PostgreSQL 18 permanece activo.
- La primera corrida del caso de descuento falló por una expectativa de prueba mal calculada (esperaba S/ 0.35 tras cambiar el precio a S/ 2.35). El valor guardado fue S/ 0.24 (10%, redondeado a céntimos); se corrigió la expectativa y la aceptación ampliada pasó. No se encontró un defecto de cálculo en producción.