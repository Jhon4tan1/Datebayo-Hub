-- Datebayo Hub · portadas comerciales locales (V7 visual)
-- Solo cambia producto.imagen_url. No modifica precio, inventario ni estado.
-- Diseñado para datebayo_hub_v3_prueba; seguro ante reejecución.
BEGIN;
DO $guard$
BEGIN
    IF current_database() <> 'datebayo_hub_v3_prueba' THEN
        RAISE EXCEPTION 'Base incorrecta: se esperaba datebayo_hub_v3_prueba y se encontró %', current_database();
    END IF;
    IF (SELECT COUNT(*) FROM public.producto) <> 52 THEN
        RAISE EXCEPTION 'El catálogo cambió desde la revisión; se esperaba 52 productos.';
    END IF;
END
$guard$;

CREATE TEMP TABLE _datebayo_v7_cover_map (
    id_producto INTEGER PRIMARY KEY,
    imagen_nueva TEXT NOT NULL,
    imagen_anterior TEXT NOT NULL
) ON COMMIT DROP;
INSERT INTO _datebayo_v7_cover_map (id_producto, imagen_nueva, imagen_anterior) VALUES
    (1, '/resources/images/products/cover-cinema-popcorn.webp', '/resources/images/products/dh-05.svg'),
    (2, '/resources/images/products/cover-cinema-amber.webp', '/resources/images/products/dh-03.svg'),
    (3, '/resources/images/products/cover-cinema-red-seats.webp', '/resources/images/products/dh-04.svg'),
    (4, '/resources/images/products/cover-cinema-audience.webp', '/resources/images/products/dh-01.svg'),
    (5, '/resources/images/products/cover-music-stage.webp', '/resources/images/products/dh-15.svg'),
    (6, '/resources/images/products/cover-music-stage.webp', '/resources/images/products/dh-14.svg'),
    (7, '/resources/images/products/cover-gaming-setup.webp', '/resources/images/products/category-gaming.svg'),
    (8, '/resources/images/products/cover-anime-illustration.webp', '/resources/images/products/dh-06.svg'),
    (9, '/resources/images/products/cover-cinema-amber.webp', '/resources/images/products/dh-03.svg'),
    (10, '/resources/images/products/cover-cinema-audience.webp', '/resources/images/products/dh-07.svg'),
    (11, '/resources/images/products/cover-cinema-audience.webp', '/resources/images/products/dh-01.svg'),
    (12, '/resources/images/products/cover-cinema-red-seats.webp', '/resources/images/products/dh-04.svg'),
    (13, '/resources/images/products/cover-cinema-popcorn.webp', '/resources/images/products/dh-05.svg'),
    (14, '/resources/images/products/cover-music-stage.webp', '/resources/images/products/dh-14.svg'),
    (15, '/resources/images/products/cover-music-stage.webp', '/resources/images/products/dh-15.svg'),
    (16, '/resources/images/products/cover-gaming-neon-keys.webp', '/resources/images/products/dh-31.svg'),
    (17, '/resources/images/products/cover-gaming-hands.webp', '/resources/images/products/dh-32.svg'),
    (18, '/resources/images/products/cover-gaming-neon-keys.webp', '/resources/images/products/dh-33.svg'),
    (19, '/resources/images/products/cover-gaming-setup.webp', '/resources/images/products/dh-34.svg'),
    (20, '/resources/images/products/cover-gaming-purple-keys.webp', '/resources/images/products/dh-35.svg'),
    (21, '/resources/images/products/cover-gaming-purple-keys.webp', '/resources/images/products/dh-36.svg'),
    (22, '/resources/images/products/cover-gaming-hands.webp', '/resources/images/products/dh-25.svg'),
    (23, '/resources/images/products/cover-gaming-hands.webp', '/resources/images/products/dh-26.svg'),
    (24, '/resources/images/products/cover-gaming-setup.webp', '/resources/images/products/dh-20.svg'),
    (25, '/resources/images/products/cover-gaming-setup.webp', '/resources/images/products/dh-21.svg'),
    (26, '/resources/images/products/cover-gaming-neon-keys.webp', '/resources/images/products/dh-22.svg'),
    (27, '/resources/images/products/cover-gaming-setup.webp', '/resources/images/products/dh-23.svg'),
    (28, '/resources/images/products/cover-gaming-setup.webp', '/resources/images/products/dh-24.svg'),
    (29, '/resources/images/products/cover-digital-planner.webp', '/resources/images/products/dh-42.svg'),
    (30, '/resources/images/products/cover-digital-planner.webp', '/resources/images/products/dh-43.svg'),
    (31, '/resources/images/products/cover-study-tablet.webp', '/resources/images/products/dh-40.svg'),
    (32, '/resources/images/products/cover-study-tablet.webp', '/resources/images/products/dh-41.svg'),
    (33, '/resources/images/products/cover-creative-studio.webp', '/resources/images/products/dh-39.svg'),
    (34, '/resources/images/products/cover-creative-studio.webp', '/resources/images/products/dh-38.svg'),
    (35, '/resources/images/products/cover-creative-studio.webp', '/resources/images/products/dh-44.svg'),
    (36, '/resources/images/products/cover-technology-workstation.webp', '/resources/images/products/dh-37.svg'),
    (37, '/resources/images/products/cover-sports-stadium.webp', '/resources/images/products/dh-12.svg'),
    (38, '/resources/images/products/cover-sports-stadium.webp', '/resources/images/products/dh-13.svg'),
    (39, '/resources/images/products/cover-anime-sketch.webp', '/resources/images/products/dh-11.svg'),
    (40, '/resources/images/products/cover-cinema-amber.webp', '/resources/images/products/dh-08.svg'),
    (41, '/resources/images/products/cover-cinema-audience.webp', '/resources/images/products/dh-09.svg'),
    (42, '/resources/images/products/cover-cinema-popcorn.webp', '/resources/images/products/dh-10.svg'),
    (43, '/resources/images/products/cover-cinema-audience.webp', '/resources/images/products/dh-02.svg'),
    (44, '/resources/images/products/cover-music-stage.webp', '/resources/images/products/dh-16.svg'),
    (45, '/resources/images/products/cover-music-stage.webp', '/resources/images/products/dh-17.svg'),
    (46, '/resources/images/products/cover-music-stage.webp', '/resources/images/products/dh-18.svg'),
    (47, '/resources/images/products/cover-music-stage.webp', '/resources/images/products/dh-19.svg'),
    (48, '/resources/images/products/cover-gaming-neon-keys.webp', '/resources/images/products/dh-28.svg'),
    (49, '/resources/images/products/cover-gaming-neon-keys.webp', '/resources/images/products/dh-29.svg'),
    (50, '/resources/images/products/cover-gaming-purple-keys.webp', '/resources/images/products/dh-30.svg'),
    (51, '/resources/images/products/cover-gaming-hands.webp', '/resources/images/products/dh-27.svg'),
    (52, '/resources/images/products/cover-technology-workstation.webp', '/resources/images/products/dh-45.svg');

DO $precheck$
DECLARE compatibles INTEGER;
BEGIN
    SELECT COUNT(*) INTO compatibles
    FROM public.producto p
    JOIN _datebayo_v7_cover_map m ON m.id_producto = p.id_producto
    WHERE p.imagen_url IN (m.imagen_anterior, m.imagen_nueva);
    IF compatibles <> 52 THEN
        RAISE EXCEPTION 'Hay imágenes cambiadas manualmente; no se realizó ninguna actualización.';
    END IF;
END
$precheck$;

UPDATE public.producto p
SET imagen_url = m.imagen_nueva
FROM _datebayo_v7_cover_map m
WHERE p.id_producto = m.id_producto
  AND p.imagen_url = m.imagen_anterior;

DO $verify$
DECLARE correctas INTEGER;
BEGIN
    SELECT COUNT(*) INTO correctas
    FROM public.producto p
    JOIN _datebayo_v7_cover_map m ON m.id_producto = p.id_producto
    WHERE p.imagen_url = m.imagen_nueva;
    IF correctas <> 52 THEN
        RAISE EXCEPTION 'La verificación visual falló: se esperaban 52 asignaciones y se encontraron %.', correctas;
    END IF;
END
$verify$;
COMMIT;

-- Crunchyroll (ID 8) y Anime Onegai (ID 39) conservan su ruta actual:
-- no se incluyeron artes de personajes sin permiso comercial verificable.
SELECT current_database() AS base_objetivo,
       COUNT(*) FILTER (WHERE imagen_url LIKE '/resources/images/products/cover-%.webp') AS productos_con_portada_fotografica,
       COUNT(*) FILTER (WHERE id_producto IN (8, 39)) AS productos_anime_pendientes
FROM public.producto;