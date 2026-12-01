# Aceptación Stage 3 — Formulario dinámico de inventario

Esta aceptación ejecuta los formularios reales de Facelets/JSF contra Jetty y PostgreSQL. No se limita a llamar métodos DAO. Todos los registros usan correo, contraseñas y códigos ficticios y se limpian en `finally`.

## Cobertura

`Stage3InventoryFormAcceptanceTest`:

- Comprueba la vista `admin/inventario.xhtml`, el formulario único `inventoryEntry`, la selección de producto mediante `f:ajax` y el POST de guardado.
- Recorre tipos `CUENTA_PERFIL`, `SUSCRIPCION`, `CUENTA_COMPLETA`, `RECARGA`, `LICENCIA_DIGITAL` y `TARJETA_DIGITAL`.
- Verifica que cada tipo muestre solo sus campos. Para perfiles prueba nombre y PIN vacío; para cuenta completa, correo y contraseña; para gaming, cantidad; para licencias/tarjetas, un código.
- Contrasta cantidades de PostgreSQL, `CatalogDAO.getAllProductsForAdmin()`, JSON `GET /api/v1/productos/{id}` y el stock presentado en la tienda del cliente.
- Comprueba AES-GCM y que el texto plano no aparezca en las tablas; el PIN de perfil vacío permanece nulo.
- Tras cada cuenta completa, licencia o tarjeta, comprueba que la unidad aparece en la tabla administrativa de unidades digitales y que el HTML no revela la credencial. La tabla de cuentas con perfiles se identifica por separado.
- Cambia la misma vista JSF entre es/en/pt/fr/it y busca marcadores de traducción no resueltos.
- Limpia las filas ficticias de producto, cuentas, perfiles, unidades digitales, movimientos e identidades.

Las dos pruebas de regresión del mismo corte son `Stage2DatabaseAcceptanceTest` y `Stage3PurchaseAcceptanceTest`. Verifican los permisos/rutas y el proceso de compra Stage 3 previamente automatizado.

## Resultado real — 29 de noviembre de 2026

- `Stage3InventoryFormAcceptanceTest`: **2 ejecutadas, 2 aprobadas, 0 fallidas, 0 errores, 0 omitidas**.
- `Stage2DatabaseAcceptanceTest`: **1 ejecutada, 1 aprobada**.
- `Stage3PurchaseAcceptanceTest`: **1 ejecutada, 1 aprobada**.
- Stage 2 incluye una compra/entrega de cuenta `SUSCRIPCION` ficticia y comprueba el par correo/contraseña mostrado al cliente tras descifrado.
- En una corrida combinada posterior al `clean`: **4 ejecutadas, 4 aprobadas, 0 fallidas, 0 errores, 0 omitidas**.
- `mvn clean verify`: **22 pruebas, 19 aprobadas, 0 fallidas, 0 errores, 3 omitidas intencionalmente** (las tres aceptaciones HTTP/PostgreSQL opt-in necesitan que la base y Jetty estén disponibles). `BUILD SUCCESS`; generó el WAR actualizado.
- Tras añadir el listado separado de unidades digitales se reinició Jetty con `mvn clean jetty:run`; una primera prueba contra la instancia antigua no encontró el HTML recién modificado. Con la instancia reconstruida, `Stage3InventoryFormAcceptanceTest`: **2/2 aprobadas**; después `mvn verify`: **22 pruebas, 19 aprobadas, 0 fallidas, 0 errores y 3 omitidas**, `BUILD SUCCESS`, WAR actualizado.
- Las pruebas se corrieron contra `datebayo_hub_v3_prueba` en PostgreSQL 18.6 y Jetty 12.0.41 en `localhost:8082/datebayo`.
- La consulta previa devolvió explícitamente `current_database() = datebayo_hub_v3_prueba`. La URL persistente en `~/.datebayo/config.properties` apuntaba a `datebayo_hub`, por lo que se anuló solo en el entorno de cada proceso Maven/Jetty; el archivo no se editó. No se consultó `datebayo_hub`.
- La consulta SQL posterior mostró cero usuarios, productos, movimientos de recarga y pedidos de los prefijos usados en los fixtures. Los puertos 5432 y 8082 continúan escuchando.
- El conteo global actual es 52 productos y 7 usuarios. El corte Stage 2 anterior dejó escrito “8 usuarios”; la diferencia queda registrada como discrepancia histórica y no se ajustó ningún dato para forzar la coincidencia. Los usuarios ficticios de estas pruebas no permanecen.
- No mezclar el resultado de `clean verify` con las cuatro pruebas funcionales HTTP/JSF: la primera omite las integraciones por diseño; la segunda las habilita y las ejecuta.
- No se tomó captura visual nativa adicional; se validó HTML generado, ciclo JSF Ajax/POST, contenido localizado y CSS responsive. La revisión visual con navegador queda pendiente.

## Repetir en Windows sin cambiar la configuración permanente

Confirma primero que PostgreSQL 18 esté activo en 5432 y que exista `datebayo_hub_v3_prueba` con V2, V3 y V4 ya aplicadas. Abre dos terminales PowerShell desde `C:\java\Desarrolloweb\datebayo-v3-work`. En cada terminal, configura las variables temporalmente. La contraseña se toma del archivo local en memoria y no se imprime:

```powershell
$cfg = Join-Path $env:USERPROFILE '.datebayo\config.properties'
$lines = Get-Content -LiteralPath $cfg
$userLine = $lines | Where-Object { $_ -match '^datebayo\.db\.user=' } | Select-Object -First 1
$pwLine = $lines | Where-Object { $_ -match '^datebayo\.db\.password= omitido
if (-not $pwLine) { throw 'Falta la contraseña local configurada para PostgreSQL.' }
$env:DATEBAYO_DB_URL = 'jdbc:postgresql://localhost:5432/datebayo_hub_v3_prueba'
$env:DATEBAYO_DB_USER = if ($userLine) { $userLine.Substring('datebayo.db.user='.Length) } else { 'postgres' }
$env:DATEBAYO_DB_PASSWORD = omitido
```

En la primera terminal inicia Jetty; conserva esa terminal activa:

```powershell
& 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.2\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' clean jetty:run
```

En la segunda terminal repite el bloque de variables anterior, luego activa las aceptaciones y ejecútalas:

```powershell
$env:DATEBAYO_RUN_DB_TESTS = '1'
$env:DATEBAYO_RUN_STAGE3_TESTS = '1'
& 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.2\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' '-Dtest=Stage2DatabaseAcceptanceTest,Stage3PurchaseAcceptanceTest,Stage3InventoryFormAcceptanceTest' -DfailIfNoTests=false test
```

Resultado esperado: cuatro pruebas ejecutadas y aprobadas. Para `mvn clean verify` estándar, detén Jetty con `Ctrl+C` y no definas `DATEBAYO_RUN_DB_TESTS`/`DATEBAYO_RUN_STAGE3_TESTS`; las aceptaciones con PostgreSQL se omiten deliberadamente si no se habilitan. Al terminar las pruebas HTTP, detén Jetty con `Ctrl+C`. Las variables anteriores desaparecen al cerrar cada terminal y no alteran la configuración permanente.
