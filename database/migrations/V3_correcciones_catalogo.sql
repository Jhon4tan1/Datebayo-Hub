-- Datebayo Hub V3: catálogo, alias históricos e inventario clasificado.
-- PostgreSQL 14+. Aplicar DESPUÉS de database/migrations/V2_mejoras_comerciales.sql.
-- Migración aditiva e idempotente: no ejecuta DELETE, DROP, TRUNCATE ni cambia IDs de productos.
BEGIN;

ALTER TABLE producto ADD COLUMN IF NOT EXISTS notas_admin TEXT;
ALTER TABLE inventario ADD COLUMN IF NOT EXISTS es_demo BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE inventario i SET es_demo = p.es_demo
FROM producto p WHERE p.id_producto=i.id_producto AND i.es_demo IS DISTINCT FROM p.es_demo;

CREATE TABLE IF NOT EXISTS categoria_alias_catalogo_v3 (
    id_categoria_alias INT PRIMARY KEY REFERENCES categoria(id_categoria) ON DELETE RESTRICT,
    id_categoria_canonica INT NOT NULL REFERENCES categoria(id_categoria) ON DELETE RESTRICT,
    nombre_original TEXT NOT NULL,
    registro_original JSONB NOT NULL,
    registrado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (id_categoria_alias <> id_categoria_canonica)
);

CREATE TABLE IF NOT EXISTS producto_alias_catalogo_v3 (
    id_producto_alias INT PRIMARY KEY REFERENCES producto(id_producto) ON DELETE RESTRICT,
    id_producto_canonico INT NOT NULL REFERENCES producto(id_producto) ON DELETE RESTRICT,
    motivo VARCHAR(200) NOT NULL,
    registro_original JSONB NOT NULL,
    registrado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (id_producto_alias <> id_producto_canonico)
);
CREATE INDEX IF NOT EXISTS ix_producto_alias_canonico_v3
    ON producto_alias_catalogo_v3(id_producto_canonico);
CREATE TABLE IF NOT EXISTS producto_precio_snapshot_catalogo_v3 (
    id_snapshot BIGSERIAL PRIMARY KEY,
    id_producto INT NOT NULL REFERENCES producto(id_producto) ON DELETE RESTRICT,
    precio_original NUMERIC(10,2) NOT NULL,
    motivo VARCHAR(200) NOT NULL,
    registrado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(id_producto,motivo)
);

-- Conserva las advertencias heredadas en el panel de administración.
UPDATE producto
SET notas_admin = NULLIF(BTRIM(CONCAT_WS(E'\n', NULLIF(notas_admin, ''),
                 CASE WHEN descripcion ILIKE 'Oferta de proveedor independiente;%'
                           OR descripcion ILIKE 'Borrador:%'
                      THEN descripcion END)), '')
WHERE descripcion ILIKE 'Oferta de proveedor independiente;%'
   OR descripcion ILIKE 'Borrador:%';

-- Categorías iguales o sinónimas conservan sus IDs y una fotografía JSON del registro antiguo.
WITH base AS (
    SELECT c.*,
           regexp_replace(translate(lower(btrim(c.nombre)), 'áéíóúüñ', 'aeiouun'), '[^a-z0-9]', '', 'g') AS nombre_norm
    FROM categoria c
), agrupadas AS (
    SELECT b.*,
           CASE
             WHEN nombre_norm IN ('video','videos','pelicula','peliculas','movie','movies','cine') THEN 'peliculas'
             WHEN nombre_norm IN ('musica','music') THEN 'musica'
             WHEN nombre_norm IN ('licenciasdesoftware','software') THEN 'licenciasdesoftware'
             WHEN nombre_norm IN ('juegosmoviles','juegomovil','mobilegames') THEN 'juegosmoviles'
             WHEN nombre_norm IN ('freefire','freefirediamantes') THEN 'freefire'
             WHEN nombre_norm IN ('steampc','steamypc') THEN 'steamypc'
             ELSE nombre_norm
           END AS grupo
    FROM base b
), ranked AS (
    SELECT a.*,
           FIRST_VALUE(id_categoria) OVER (
               PARTITION BY grupo ORDER BY (nombre_norm=grupo) DESC, id_categoria
           ) AS canon_id,
           ROW_NUMBER() OVER (
               PARTITION BY grupo ORDER BY (nombre_norm=grupo) DESC, id_categoria
           ) AS rn
    FROM agrupadas a
)
INSERT INTO categoria_alias_catalogo_v3(id_categoria_alias,id_categoria_canonica,nombre_original,registro_original)
SELECT id_categoria,canon_id,nombre,to_jsonb(ranked)
FROM ranked WHERE rn>1
ON CONFLICT(id_categoria_alias) DO NOTHING;

UPDATE producto p SET id_categoria = ca.id_categoria_canonica
FROM categoria_alias_catalogo_v3 ca
WHERE p.id_categoria=ca.id_categoria_alias AND p.id_categoria IS DISTINCT FROM ca.id_categoria_canonica;

UPDATE categoria c SET division = CASE
    WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('peliculas','pelicula','video','videos','movie','movies','cine','series','anime','musica','music','deportes','sports')
      THEN 'STREAMING_ENTERTAINMENT'
    WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('videojuegos','free fire','freefire','roblox','steam y pc','steamy pc','juegos móviles','juegos moviles','juegosmoviles','tarjetas digitales')
      THEN 'GAMING_TOPUP'
    WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('inteligencia artificial','inteligenciaartificial','diseño','diseno','edición de video','edicion de video','educación','educacion','productividad')
      THEN 'AI_PRODUCTIVITY'
    ELSE COALESCE(NULLIF(c.division,''),'TECH_SOFTWARE') END
WHERE c.division IS DISTINCT FROM CASE
    WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('peliculas','pelicula','video','videos','movie','movies','cine','series','anime','musica','music','deportes','sports') THEN 'STREAMING_ENTERTAINMENT'
    WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('videojuegos','free fire','freefire','roblox','steam y pc','steamy pc','juegos móviles','juegos moviles','juegosmoviles','tarjetas digitales') THEN 'GAMING_TOPUP'
    WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('inteligencia artificial','inteligenciaartificial','diseño','diseno','edición de video','edicion de video','educación','educacion','productividad') THEN 'AI_PRODUCTIVITY'
    ELSE COALESCE(NULLIF(c.division,''),'TECH_SOFTWARE') END;

-- Los duplicados mantienen sus IDs, precios, stock y FKs de ventas; el catálogo expone el canónico.
WITH candidatos AS (
    SELECT p.*,
           regexp_replace(translate(lower(btrim(p.nombre)), 'áéíóúüñ', 'aeiouun'), '[^a-z0-9]', '', 'g') AS nombre_norm
    FROM producto p
    WHERE NOT EXISTS (SELECT 1 FROM producto_alias_catalogo_v3 a WHERE a.id_producto_alias=p.id_producto)
), ranked AS (
    SELECT c.*,
           FIRST_VALUE(id_producto) OVER (
               PARTITION BY nombre_norm
               ORDER BY (sku='DH-15') DESC, (sku LIKE 'DH-%') DESC, id_producto
           ) AS canon_id,
           ROW_NUMBER() OVER (
               PARTITION BY nombre_norm
               ORDER BY (sku='DH-15') DESC, (sku LIKE 'DH-%') DESC, id_producto
           ) AS rn
    FROM candidatos c WHERE nombre_norm <> ''
)
INSERT INTO producto_alias_catalogo_v3(id_producto_alias,id_producto_canonico,motivo,registro_original)
SELECT id_producto,canon_id,'Nombre de producto normalizado duplicado',to_jsonb(ranked)
FROM ranked WHERE rn>1
ON CONFLICT(id_producto_alias) DO NOTHING;

-- El precio acordado por el usuario es S/ 7.00. El valor previo del registro canónico
-- del producto y el de cada alias quedan conservados antes del cambio.
INSERT INTO producto_precio_snapshot_catalogo_v3(id_producto,precio_original,motivo)
SELECT id_producto,precio,'Precio previo a canonicalizar YouTube Premium en S/ 7.00'
FROM producto WHERE sku='DH-15' AND nombre='YouTube Premium' AND precio IS DISTINCT FROM 7.00
ON CONFLICT(id_producto,motivo) DO NOTHING;
UPDATE producto SET precio=7.00, precio_referencial=FALSE, fecha_actualizacion=CURRENT_TIMESTAMP
WHERE sku='DH-15' AND nombre='YouTube Premium' AND precio IS DISTINCT FROM 7.00;

-- Copy comercial individual para los 45 productos de la línea V2. Las advertencias van a notas_admin.
WITH copy(sku,division,categoria,descripcion,nota) AS (VALUES
 ('DH-01','STREAMING_ENTERTAINMENT','Películas','Una opción para organizar tu tiempo de películas y series con una modalidad digital de un mes. Revisa los detalles de entrega antes de confirmar.','Validar canal de suministro, disponibilidad y condiciones de uso antes de habilitar la venta.'),
 ('DH-02','STREAMING_ENTERTAINMENT','Películas','Disfruta una propuesta audiovisual de un mes con alcance y modalidad indicados en esta ficha.','Validar canal de suministro, disponibilidad y condiciones de uso antes de habilitar la venta.'),
 ('DH-03','STREAMING_ENTERTAINMENT','Series','Explora series y entretenimiento bajo demanda durante el periodo indicado en esta ficha.','Validar canal de suministro, disponibilidad y condiciones de uso antes de habilitar la venta.'),
 ('DH-04','STREAMING_ENTERTAINMENT','Películas','Encuentra películas, series y contenido familiar en una opción digital de un mes.','Validar canal de suministro, disponibilidad y condiciones de uso antes de habilitar la venta.'),
 ('DH-05','STREAMING_ENTERTAINMENT','Películas','Suma películas, series y beneficios digitales a tu experiencia de entretenimiento.','Validar canal de suministro, disponibilidad y condiciones de uso antes de habilitar la venta.'),
 ('DH-06','STREAMING_ENTERTAINMENT','Anime','Accede a una alternativa dedicada al anime y descubre historias para todos los gustos.','Validar canal de suministro, disponibilidad y condiciones de uso antes de habilitar la venta.'),
 ('DH-07','STREAMING_ENTERTAINMENT','Series','Una alternativa de entretenimiento en español con series y programación variada.','Validar canal de suministro, disponibilidad y condiciones de uso antes de habilitar la venta.'),
 ('DH-08','STREAMING_ENTERTAINMENT','Series','Propuesta de streaming para explorar series, películas y contenido original.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-09','STREAMING_ENTERTAINMENT','Series','Propuesta de streaming con películas, series y producciones originales de Apple TV+.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-10','STREAMING_ENTERTAINMENT','Series','Alternativa de entretenimiento para explorar producciones y canales de Universal+.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-11','STREAMING_ENTERTAINMENT','Anime','Una propuesta enfocada en anime para sumar nuevas historias a tu lista.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-12','STREAMING_ENTERTAINMENT','Deportes','Sigue una selección de deportes y competencias en una experiencia de streaming.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-13','STREAMING_ENTERTAINMENT','Deportes','Una propuesta para disfrutar programación deportiva y entretenimiento en vivo.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-14','STREAMING_ENTERTAINMENT','Música','Disfruta música sin anuncios y crea listas para acompañar cada momento.','Validar canal de suministro, disponibilidad y condiciones de uso antes de habilitar la venta.'),
 ('DH-15','STREAMING_ENTERTAINMENT','Música','Escucha música, videos y contenido en una experiencia digital de un mes. Precio acordado: S/ 7.00.','Precio canónico confirmado por el usuario: S/ 7.00. Revisar origen del suministro antes de habilitar la venta.'),
 ('DH-16','STREAMING_ENTERTAINMENT','Música','Una opción familiar para compartir música y contenido con los integrantes indicados en la modalidad.','Validar elegibilidad, condiciones familiares y canal de suministro antes de habilitar la venta.'),
 ('DH-17','STREAMING_ENTERTAINMENT','Música','Descubre música, estaciones y listas personalizadas en una experiencia de audio digital.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-18','STREAMING_ENTERTAINMENT','Música','Explora listas, recomendaciones y música en una alternativa de streaming de audio.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-19','STREAMING_ENTERTAINMENT','Música','Una propuesta de audio de alta calidad para disfrutar tus álbumes y artistas favoritos.','Borrador: confirmar precio, disponibilidad y canal de suministro antes de publicar.'),
 ('DH-20','GAMING_TOPUP','Free Fire','Suma el Pase Booyah a tu experiencia de juego. La atención requiere los datos de jugador indicados en el checkout.','Validar disponibilidad, precio y canal autorizado de recarga antes de publicar.'),
 ('DH-21','GAMING_TOPUP','Free Fire','Demostración académica de una recarga de 310 diamantes. No ejecuta una transacción real dentro del juego.','Inventario de demostración. No contabilizar ni presentar como unidades comerciales.'),
 ('DH-22','GAMING_TOPUP','Free Fire','Paquete de 520 diamantes para una recarga digital, sujeto a disponibilidad y verificación de jugador.','Borrador: confirmar precio y canal de recarga autorizado antes de publicar.'),
 ('DH-23','GAMING_TOPUP','Free Fire','Paquete de 2180 diamantes pensado para ampliar tus opciones dentro del juego.','Borrador: confirmar precio y canal de recarga autorizado antes de publicar.'),
 ('DH-24','GAMING_TOPUP','Free Fire','Membresía digital para jugadores que buscan beneficios adicionales durante el periodo indicado.','Borrador: confirmar precio, modalidad y canal de suministro antes de publicar.'),
 ('DH-25','GAMING_TOPUP','Roblox','Paquete digital de 80 Robux para usar en compras y experiencias compatibles de Roblox.','Borrador: confirmar región, precio y canal de suministro autorizado antes de publicar.'),
 ('DH-26','GAMING_TOPUP','Roblox','Paquete digital de 400 Robux para ampliar tus opciones en experiencias compatibles.','Borrador: confirmar región, precio y canal de suministro autorizado antes de publicar.'),
 ('DH-27','GAMING_TOPUP','Roblox','Tarjeta digital para añadir saldo a una cuenta Roblox en la región correspondiente.','Borrador: confirmar región, precio, formato y canal de suministro antes de publicar.'),
 ('DH-28','GAMING_TOPUP','Steam y PC','Tarjeta Steam Wallet de S/ 10 para añadir saldo a una cuenta compatible.','Borrador: confirmar región, precio y origen de la tarjeta antes de publicar.'),
 ('DH-29','GAMING_TOPUP','Steam y PC','Tarjeta Steam Wallet de S/ 25 para añadir saldo a una cuenta compatible.','Borrador: confirmar región, precio y origen de la tarjeta antes de publicar.'),
 ('DH-30','GAMING_TOPUP','Steam y PC','Saldo digital para contenido compatible de Dota 2 y Steam, sujeto a región y formato.','Borrador: confirmar modalidad, región, precio y canal de suministro antes de publicar.'),
 ('DH-31','GAMING_TOPUP','Juegos móviles','Puntos para Valorant que requieren validar región y datos de la cuenta antes de atender el pedido.','Borrador: confirmar importe, región y canal de suministro antes de publicar.'),
 ('DH-32','GAMING_TOPUP','Juegos móviles','Diamantes para Mobile Legends con atención asociada al ID de jugador y región.','Borrador: confirmar paquete, precio, región y canal autorizado antes de publicar.'),
 ('DH-33','GAMING_TOPUP','Juegos móviles','UC para PUBG Mobile con identificación del jugador y región de recarga.','Borrador: confirmar paquete, precio, región y canal autorizado antes de publicar.'),
 ('DH-34','GAMING_TOPUP','Juegos móviles','CP para Call of Duty con validación previa de plataforma, cuenta y región.','Borrador: confirmar paquete, plataforma, precio y canal autorizado antes de publicar.'),
 ('DH-35','GAMING_TOPUP','Juegos móviles','Gemas para Brawl Stars para una recarga asociada al jugador indicado.','Borrador: confirmar paquete, precio y canal autorizado antes de publicar.'),
 ('DH-36','GAMING_TOPUP','Juegos móviles','Pase digital para Clash of Clans sujeto a región y disponibilidad del producto.','Borrador: confirmar temporada, precio y canal de suministro antes de publicar.'),
 ('DH-37','AI_PRODUCTIVITY','Inteligencia artificial','Explora herramientas de IA conversacional para idear, resumir y organizar tareas.','Validar modalidad, condiciones de uso y canal de suministro antes de habilitar la venta.'),
 ('DH-38','AI_PRODUCTIVITY','Diseño','Crea presentaciones, publicaciones y piezas visuales con herramientas de diseño en línea.','Validar modalidad, condiciones de uso y canal de suministro antes de habilitar la venta.'),
 ('DH-39','AI_PRODUCTIVITY','Edición de video','Edita clips y prepara contenido vertical con herramientas de creación audiovisual.','Validar modalidad, condiciones de uso y canal de suministro antes de habilitar la venta.'),
 ('DH-40','AI_PRODUCTIVITY','Educación','Una herramienta digital para organizar apuntes y materiales de estudio.','Validar modalidad, condiciones de uso y canal de suministro antes de habilitar la venta.'),
 ('DH-41','AI_PRODUCTIVITY','Educación','Accede a lectura y documentos digitales en una experiencia de biblioteca en línea.','Validar modalidad, condiciones de uso y canal de suministro antes de habilitar la venta.'),
 ('DH-42','AI_PRODUCTIVITY','Productividad','Herramientas de productividad para crear documentos, hojas de cálculo y presentaciones.','Borrador: confirmar plan, número de dispositivos, precio y canal de suministro.'),
 ('DH-43','AI_PRODUCTIVITY','Productividad','Espacio de almacenamiento y herramientas digitales para organizar tus archivos.','Borrador: confirmar plan, capacidad, precio y canal de suministro.'),
 ('DH-44','AI_PRODUCTIVITY','Diseño','Aplicaciones creativas para diseño, fotografía, ilustración y producción audiovisual.','Borrador: confirmar plan, dispositivos, precio y canal de suministro.'),
 ('DH-45','TECH_SOFTWARE','Licencias de software','Licencia de sistema operativo digital sujeta a edición, región y canal autorizado.','Borrador: validar autenticidad, edición, región y documentación antes de publicar.')
), assets AS (
    SELECT c.sku,c.division,c.categoria,c.descripcion,c.nota,
           '/resources/images/products/'||lower(c.sku)||'.svg' AS imagen
    FROM copy c
)
UPDATE producto p
SET division=a.division,
    id_categoria=(SELECT c.id_categoria FROM categoria c
                  WHERE regexp_replace(translate(lower(btrim(c.nombre)),'áéíóúüñ','aeiouun'),'[^a-z0-9]','','g')
                        = regexp_replace(translate(lower(btrim(a.categoria)),'áéíóúüñ','aeiouun'),'[^a-z0-9]','','g')
                    AND NOT EXISTS (SELECT 1 FROM categoria_alias_catalogo_v3 ca WHERE ca.id_categoria_alias=c.id_categoria)
                  ORDER BY c.id_categoria LIMIT 1),
    imagen_url=a.imagen,
    descripcion=a.descripcion,
    notas_admin=CASE WHEN COALESCE(p.notas_admin,'') ILIKE '%'||a.nota||'%'
                     THEN p.notas_admin ELSE CONCAT_WS(E'\n',NULLIF(p.notas_admin,''),a.nota) END,
    fecha_actualizacion=CURRENT_TIMESTAMP
FROM assets a WHERE p.sku=a.sku;

-- Los productos heredados sin SKU reciben una descripción clara y arte de su división.
UPDATE producto p
SET division=CASE
      WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('peliculas','pelicula','video','videos','movie','movies','cine','series','anime','musica','deportes') THEN 'STREAMING_ENTERTAINMENT'
      WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('free fire','freefire','roblox','steam y pc','juegos moviles','videojuegos','juegosmoviles','tarjetas digitales') THEN 'GAMING_TOPUP'
      WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('inteligencia artificial','inteligenciaartificial','diseno','edicion de video','educacion','productividad') THEN 'AI_PRODUCTIVITY'
      ELSE COALESCE(NULLIF(p.division,''),'TECH_SOFTWARE') END,
    imagen_url=COALESCE(NULLIF(p.imagen_url,''),CASE
      WHEN p.nombre ILIKE '%netflix comple%' THEN '/resources/images/products/dh-02.svg'
      WHEN p.nombre ILIKE '%netflix%' THEN '/resources/images/products/dh-01.svg'
      WHEN p.nombre ILIKE '%max%' THEN '/resources/images/products/dh-03.svg'
      WHEN p.nombre ILIKE '%disney%' THEN '/resources/images/products/dh-04.svg'
      WHEN p.nombre ILIKE '%prime%' OR p.nombre ILIKE '%amazon%' THEN '/resources/images/products/dh-05.svg'
      WHEN p.nombre ILIKE '%crunchyroll%' THEN '/resources/images/products/dh-06.svg'
      WHEN p.nombre ILIKE '%vix%' THEN '/resources/images/products/dh-07.svg'
      WHEN p.nombre ILIKE '%paramount%' THEN '/resources/images/products/dh-08.svg'
      WHEN p.nombre ILIKE '%apple tv%' THEN '/resources/images/products/dh-09.svg'
      WHEN p.nombre ILIKE '%universal%' THEN '/resources/images/products/dh-10.svg'
      WHEN p.nombre ILIKE '%anime onegai%' THEN '/resources/images/products/dh-11.svg'
      WHEN p.nombre ILIKE '%fanatiz%' THEN '/resources/images/products/dh-12.svg'
      WHEN p.nombre ILIKE '%dgo%' THEN '/resources/images/products/dh-13.svg'
      WHEN p.nombre ILIKE '%spotify%' THEN '/resources/images/products/dh-14.svg'
      WHEN p.nombre ILIKE '%youtube famil%' THEN '/resources/images/products/dh-16.svg'
      WHEN p.nombre ILIKE '%youtube%' THEN '/resources/images/products/dh-15.svg'
      WHEN p.nombre ILIKE '%apple music%' THEN '/resources/images/products/dh-17.svg'
      WHEN p.nombre ILIKE '%deezer%' THEN '/resources/images/products/dh-18.svg'
      WHEN p.nombre ILIKE '%tidal%' THEN '/resources/images/products/dh-19.svg'
      WHEN p.nombre ILIKE '%booyah%' THEN '/resources/images/products/dh-20.svg'
      WHEN p.nombre ILIKE '%free fire%' THEN '/resources/images/products/dh-21.svg'
      WHEN p.nombre ILIKE '%roblox%' THEN '/resources/images/products/dh-25.svg'
      WHEN p.nombre ILIKE '%steam%' THEN '/resources/images/products/dh-28.svg'
      WHEN p.nombre ILIKE '%dota%' THEN '/resources/images/products/dh-30.svg'
      WHEN p.nombre ILIKE '%valorant%' THEN '/resources/images/products/dh-31.svg'
      WHEN p.nombre ILIKE '%mobile legends%' THEN '/resources/images/products/dh-32.svg'
      WHEN p.nombre ILIKE '%pubg%' THEN '/resources/images/products/dh-33.svg'
      WHEN p.nombre ILIKE '%call of duty%' THEN '/resources/images/products/dh-34.svg'
      WHEN p.nombre ILIKE '%brawl stars%' THEN '/resources/images/products/dh-35.svg'
      WHEN p.nombre ILIKE '%clash of clans%' THEN '/resources/images/products/dh-36.svg'
      WHEN p.nombre ILIKE '%chatgpt%' THEN '/resources/images/products/dh-37.svg'
      WHEN p.nombre ILIKE '%canva%' THEN '/resources/images/products/dh-38.svg'
      WHEN p.nombre ILIKE '%capcut%' THEN '/resources/images/products/dh-39.svg'
      WHEN p.nombre ILIKE '%scribd%' OR p.nombre ILIKE '%studocu%' THEN '/resources/images/products/dh-41.svg'
      WHEN p.nombre ILIKE '%microsoft%' OR p.nombre ILIKE '%office%' THEN '/resources/images/products/dh-42.svg'
      WHEN p.nombre ILIKE '%google%' THEN '/resources/images/products/dh-43.svg'
      WHEN p.nombre ILIKE '%adobe%' THEN '/resources/images/products/dh-44.svg'
      WHEN p.nombre ILIKE '%windows%' THEN '/resources/images/products/dh-45.svg'
      WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('peliculas','pelicula','video','videos','movie','movies','cine','series','anime','musica','deportes') THEN '/resources/images/products/category-streaming.svg'
      WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('free fire','freefire','roblox','steam y pc','juegos moviles','videojuegos','tarjetas digitales') THEN '/resources/images/products/category-gaming.svg'
      WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('inteligenciaartificial','diseno','ediciondevideo','educacion','productividad') THEN '/resources/images/products/category-productivity.svg'
      ELSE '/resources/images/products/category-software.svg' END),
    descripcion=CASE WHEN p.sku IS NULL OR p.sku !~ '^DH-(0[1-9]|[1-3][0-9]|4[0-5])$' THEN
      CASE WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('free fire','freefire','roblox','steam y pc','juegos moviles','videojuegos','juegosmoviles','tarjetas digitales')
        THEN 'Producto digital '||p.nombre||' para videojuegos. La modalidad, región y disponibilidad se detallan antes de confirmar el pedido.'
        WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('peliculas','pelicula','video','videos','movie','movies','cine','series','anime','musica','deportes')
        THEN 'Alternativa de entretenimiento digital '||p.nombre||' con modalidad y vigencia visibles en la ficha.'
        WHEN translate(lower(c.nombre),'áéíóúüñ','aeiouun') IN ('inteligencia artificial','inteligenciaartificial','diseno','edicion de video','educacion','productividad')
        THEN 'Herramienta digital '||p.nombre||' para apoyar actividades creativas, académicas o de productividad.'
        ELSE 'Producto digital '||p.nombre||' con edición, compatibilidad y vigencia indicadas antes de confirmar.' END
      ELSE p.descripcion END,
    notas_admin=CASE WHEN (p.descripcion ILIKE 'Oferta de proveedor independiente;%'
                           OR p.descripcion ILIKE 'Borrador:%')
                       AND COALESCE(p.notas_admin,'') NOT LIKE '%'||p.descripcion||'%'
                     THEN CONCAT_WS(E'\n',NULLIF(p.notas_admin,''),p.descripcion)
                     WHEN (p.sku IS NULL OR p.sku !~ '^DH-(0[1-9]|[1-3][0-9]|4[0-5])$')
                          AND NOT p.es_demo AND NOT p.venta_verificada
                          AND COALESCE(p.notas_admin,'') NOT ILIKE '%validar el suministro comercial%'
                     THEN CONCAT_WS(E'\n',NULLIF(p.notas_admin,''),'Registro heredado: validar el suministro comercial, el precio y la disponibilidad antes de activar la venta.')
                     ELSE p.notas_admin END,
    fecha_actualizacion=CURRENT_TIMESTAMP
FROM categoria c
WHERE c.id_categoria=p.id_categoria
  AND (p.sku IS NULL OR p.sku !~ '^DH-(0[1-9]|[1-3][0-9]|4[0-5])$');

-- Los registros heredados con imagen generada anterior también pasan al arte local de V3.
UPDATE producto p SET imagen_url=CASE
    WHEN p.nombre ILIKE '%netflix comple%' THEN '/resources/images/products/dh-02.svg'
    WHEN p.nombre ILIKE '%netflix%' THEN '/resources/images/products/dh-01.svg'
    WHEN p.nombre ILIKE '%max%' THEN '/resources/images/products/dh-03.svg'
    WHEN p.nombre ILIKE '%disney%' THEN '/resources/images/products/dh-04.svg'
    WHEN p.nombre ILIKE '%prime%' OR p.nombre ILIKE '%amazon%' THEN '/resources/images/products/dh-05.svg'
    WHEN p.nombre ILIKE '%crunchyroll%' THEN '/resources/images/products/dh-06.svg'
    WHEN p.nombre ILIKE '%vix%' THEN '/resources/images/products/dh-07.svg'
    WHEN p.nombre ILIKE '%paramount%' THEN '/resources/images/products/dh-08.svg'
    WHEN p.nombre ILIKE '%apple tv%' THEN '/resources/images/products/dh-09.svg'
    WHEN p.nombre ILIKE '%universal%' THEN '/resources/images/products/dh-10.svg'
    WHEN p.nombre ILIKE '%anime onegai%' THEN '/resources/images/products/dh-11.svg'
    WHEN p.nombre ILIKE '%fanatiz%' THEN '/resources/images/products/dh-12.svg'
    WHEN p.nombre ILIKE '%dgo%' THEN '/resources/images/products/dh-13.svg'
    WHEN p.nombre ILIKE '%spotify%' THEN '/resources/images/products/dh-14.svg'
    WHEN p.nombre ILIKE '%youtube famil%' THEN '/resources/images/products/dh-16.svg'
    WHEN p.nombre ILIKE '%youtube%' THEN '/resources/images/products/dh-15.svg'
    WHEN p.nombre ILIKE '%apple music%' THEN '/resources/images/products/dh-17.svg'
    WHEN p.nombre ILIKE '%deezer%' THEN '/resources/images/products/dh-18.svg'
    WHEN p.nombre ILIKE '%tidal%' THEN '/resources/images/products/dh-19.svg'
    WHEN p.nombre ILIKE '%booyah%' THEN '/resources/images/products/dh-20.svg'
    WHEN p.nombre ILIKE '%free fire%' THEN '/resources/images/products/dh-21.svg'
    WHEN p.nombre ILIKE '%roblox%' THEN '/resources/images/products/dh-25.svg'
    WHEN p.nombre ILIKE '%steam%' THEN '/resources/images/products/dh-28.svg'
    WHEN p.nombre ILIKE '%dota%' THEN '/resources/images/products/dh-30.svg'
    WHEN p.nombre ILIKE '%valorant%' THEN '/resources/images/products/dh-31.svg'
    WHEN p.nombre ILIKE '%mobile legends%' THEN '/resources/images/products/dh-32.svg'
    WHEN p.nombre ILIKE '%pubg%' THEN '/resources/images/products/dh-33.svg'
    WHEN p.nombre ILIKE '%call of duty%' THEN '/resources/images/products/dh-34.svg'
    WHEN p.nombre ILIKE '%brawl stars%' THEN '/resources/images/products/dh-35.svg'
    WHEN p.nombre ILIKE '%clash of clans%' THEN '/resources/images/products/dh-36.svg'
    WHEN p.nombre ILIKE '%chatgpt%' THEN '/resources/images/products/dh-37.svg'
    WHEN p.nombre ILIKE '%canva%' THEN '/resources/images/products/dh-38.svg'
    WHEN p.nombre ILIKE '%capcut%' THEN '/resources/images/products/dh-39.svg'
    WHEN p.nombre ILIKE '%scribd%' OR p.nombre ILIKE '%studocu%' THEN '/resources/images/products/dh-41.svg'
    WHEN p.nombre ILIKE '%microsoft%' OR p.nombre ILIKE '%office%' THEN '/resources/images/products/dh-42.svg'
    WHEN p.nombre ILIKE '%google%' THEN '/resources/images/products/dh-43.svg'
    WHEN p.nombre ILIKE '%adobe%' THEN '/resources/images/products/dh-44.svg'
    WHEN p.nombre ILIKE '%windows%' THEN '/resources/images/products/dh-45.svg'
    WHEN p.division='STREAMING_ENTERTAINMENT' THEN '/resources/images/products/category-streaming.svg'
    WHEN p.division='GAMING_TOPUP' THEN '/resources/images/products/category-gaming.svg'
    WHEN p.division='AI_PRODUCTIVITY' THEN '/resources/images/products/category-productivity.svg'
    ELSE '/resources/images/products/category-software.svg' END
WHERE p.sku IS NULL OR p.sku !~ '^DH-(0[1-9]|[1-3][0-9]|4[0-5])$';

-- Garantiza que la marca de inventario siga la clasificación del producto en altas antiguas.
CREATE OR REPLACE FUNCTION sync_inventario_demo_catalogo_v3() RETURNS trigger AS $$
DECLARE
    v_es_demo BOOLEAN;
BEGIN
    SELECT p.es_demo INTO v_es_demo FROM producto p WHERE p.id_producto=NEW.id_producto;
    NEW.es_demo := COALESCE(v_es_demo,FALSE);
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_sync_inventario_demo_catalogo_v3' AND tgrelid='inventario'::regclass) THEN
        EXECUTE 'CREATE TRIGGER trg_sync_inventario_demo_catalogo_v3
                 BEFORE INSERT OR UPDATE OF id_producto, es_demo ON inventario
                 FOR EACH ROW EXECUTE FUNCTION sync_inventario_demo_catalogo_v3()';
    END IF;
END $$;

COMMIT;
