# Auditoría académica final — Datebayo Hub

**Corte:** 1 de diciembre de 2026
**Fuente principal:** Consigna_Proyecto_Final_DWI.docx
**Alcance:** revisión del código y del repositorio local. No se modificó ni consultó PostgreSQL; no se inició Jetty ni se publicó/configuró un remoto.

## Conclusión ejecutiva

Se cerraron las observaciones documentales y de privacidad: el aviso oficial de TMDB ahora se resuelve desde los seis bundles, README documenta puerto, contexto, configuración y orden de instalación, y el commit inicial local se depuró para excluir archivo ZIP y configuración privada. Se conservan copias locales de los archivos excluidos.

El propietario confirma haber probado búsquedas reales de películas, sinopsis, portadas y disponibilidad en Perú desde IntelliJ. En esta revisión Jetty 8082 no estaba escuchando, por lo que esa confirmación no se repitió aquí. El manejo de errores y el estado sin resultados se revisaron en código y se añadieron pruebas dirigidas de fixtures. No se ejecutaron porque no hay Maven disponible en este entorno.

**Estimación técnica provisional: 18/20** (Facelets 4, Resource Bundles 4, EL/Managed Beans 4, REST 4, Reingeniería/GitHub/sustentación 2). Es una estimación de preparación, no una calificación del docente ni una garantía de 20/20. GitHub todavía no tiene remoto y la sustentación está pendiente; la consigna advierte que la falta de repositorio o defensa puede implicar nota 0.

## Matriz oficial

| Criterio | Evidencia y estado | Pendiente | Estimación |
|---|---|---|---:|
| Facelets | Las vistas usan layout.xhtml y fragmentos compartidos; el mapa de las 15 JSP APF2 está en MIGRACION_APF2.md. | Revisión visual de todas las pantallas en la sustentación; no se repitió en esta tarea. | 4/4 |
| Resource Bundles | El aviso obligatorio se externalizó con discovery.legal.notice en messages.properties y variantes ES/EN/PT/FR/IT. La vista usa EL. Se cotejaron estáticamente las claves de los seis bundles; la ejecución Maven de la prueba de paridad está pendiente. | Mantener las claves sincronizadas con futuros cambios. | 4/4 |
| EL y Managed Beans | CatalogAdminBean, vistas JSF, fachadas y DAO separan interacción, validación y persistencia; la evidencia de aceptación previa permanece en docs. | La aceptación PostgreSQL no se repitió porque 5432 no estaba activo. | 4/4 |
| Integración API REST | TMDB procesa JSON/Bearer; el propietario reporta resultados reales desde IntelliJ. Los errores por estado/red y búsquedas vacías tienen tratamiento en código y pruebas dirigidas. | Jetty no estaba activo en esta revisión; no se hizo una llamada real nueva a TMDB. | 4/4 |
| Reingeniería, GitHub y sustentación | Continuidad APF2 y pruebas previas documentadas. Commit inicial local depurado, sin remoto configurado. | Publicar tras una última revisión desde GitHub Desktop y realizar la defensa. | 2/4 |

## TMDB: evidencia y límites

- **Confirmación del propietario:** búsquedas reales, sinopsis, imágenes y proveedores de Perú ya se comprobaron personalmente en IntelliJ.
- **Estado observado en esta sesión:** netstat no encontró listener en 8082; la página de Descubre qué ver no respondió. No se intentó iniciar Jetty ni se leyó el token.
- **Revisión técnica:** TmdbService clasifica 400/422, 401/403, 404, 429, 5xx, JSON inválido, timeout e IO. DiscoveryBean conserva errores de proveedores/géneros separados del error de búsqueda. Una lista vacía sin error activa el mensaje “sin resultados”; un error de consulta no se confunde con lista vacía.
- **Pruebas añadidas, ejecución pendiente:** TmdbServiceTest cubre JSON de fixture, 429 y respuesta vacía; DiscoveryBeanTest cubre errores de metadatos, error de búsqueda y estado vacío. No contactan TMDB ni acreditan disponibilidad live.

El archivo privado del token es %USERPROFILE%\\.datebayo\\config.properties; no se leyó ni imprimió su valor.

## README e instalación

README ahora identifica puerto 8082 y contexto /datebayo, requisitos, configuración local del profesor, token privado y distinción entre instalación general y datos demo. El instalador psql ejecuta esquema base y V2–V4; se documenta respaldo verificado antes de V5 y orden V5, V6. La secuencia se contrastó con encabezados/dependencias de los scripts, pero no se aplicó a una base en esta tarea.

DEMO_DATA, DEMO_STOCK_ELIGIBILITY y V7 siguen siendo opcionales/restringidos a datebayo_hub_v3_prueba. No son parte del alta general. La migración 001 aplica solo a una instalación JSF anterior que no tenga la tabla gaming correspondiente.

## Revisión de publicación Git

- El repositorio tenía un commit inicial local en main, 275 archivos y ningún remoto.
- Se retiraron del índice e historial el ZIP DatebayoHub-Final.zip y src/main/resources/config.properties; ambos permanecen en el disco local y están ignorados.
- Se agregaron reglas para archivos de configuración local, tokens, llaves, respaldos, dumps y archivos comprimidos. Se conserva config.local.properties.example, sin secreto.
- Se retiraron contraseñas de demostración en texto plano de comentarios/documentación; los datos semilla mantienen únicamente hashes de contraseña.
- Se generalizaron rutas con perfil de Windows en Markdown. No se encontraron archivos QR personales, comprobantes ni archivos de respaldo en la lista final rastreada.
- Se amendó el commit inicial no publicado y se podaron los objetos inaccesibles. No se añadió remoto ni se publicó.
- La revisión de patrones no sustituye la revisión humana final de GitHub Desktop; hacerla antes de crear el remoto.

## Cambios comprobados

Aviso legal TMDB y seis bundles; README e instalador psql; presentación de errores de filtros en DiscoveryBean y XHTML; pruebas dirigidas de errores/resultados vacíos; .gitignore; eliminación del índice/historial del ZIP y config privada; sanitización de documentos; actualización de informes académicos.

No se modificó código de comercio, inventario, pagos, catálogo, imágenes ni PostgreSQL.
