-- =====================================================================
--  DATEBAYO HUB  -  Script de instalación idempotente Datebayo Hub V2 (PostgreSQL 14+)
--  Proyecto Final DWI - Reingeniería a JSF
--
--  Instalación desde cero: sigue README.md; aplica este esquema y V2-V4,
--      respalda antes de V5 y luego ejecuta V5 y V6.
--  El instalador psql ejecuta este esquema y V2-V4. En pgAdmin sigue
--      el orden de README.md y confirma la base activa.
--
--  El script es idempotente para una base Datebayo Hub con este esquema.
--  No lo ejecutes directamente sobre la base APF2 original: sus tablas y
--  columnas pueden tener otra estructura. Usa una migración revisada.
--
-- Usuarios semilla académicos: las credenciales se entregan por canal privado; no usar en producción.
-- =====================================================================

BEGIN;

-- ---------------------------------------------------------------------
-- 1. USUARIOS Y ROLES
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS rol (
    id_rol       SERIAL PRIMARY KEY,
    nombre       VARCHAR(30)  NOT NULL UNIQUE,
    descripcion  VARCHAR(150)
);

CREATE TABLE IF NOT EXISTS usuario (
    id_usuario     SERIAL PRIMARY KEY,
    nombres        VARCHAR(100) NOT NULL,
    apellidos      VARCHAR(100) NOT NULL,
    correo         VARCHAR(120) NOT NULL UNIQUE,
    password_hash  VARCHAR(255) NOT NULL,
    telefono       VARCHAR(20),
    estado         VARCHAR(20)  NOT NULL DEFAULT 'activo',
    fecha_registro TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ultimo_acceso  TIMESTAMP
);
-- APF3: DNI del usuario (se autocompleta con la API de RENIEC al registrarse)
ALTER TABLE usuario ADD COLUMN IF NOT EXISTS dni VARCHAR(15);
CREATE UNIQUE INDEX IF NOT EXISTS ux_usuario_dni ON usuario (dni) WHERE dni IS NOT NULL;
-- el estado 'inactivo' lo usa la baja lógica de empleados
ALTER TABLE usuario DROP CONSTRAINT IF EXISTS usuario_estado_check;
ALTER TABLE usuario ADD CONSTRAINT usuario_estado_check
    CHECK (estado IN ('activo','bloqueado','pendiente','inactivo'));

CREATE TABLE IF NOT EXISTS usuario_rol (
    id_usuario INT NOT NULL REFERENCES usuario(id_usuario) ON DELETE CASCADE,
    id_rol     INT NOT NULL REFERENCES rol(id_rol),
    PRIMARY KEY (id_usuario, id_rol)
);

CREATE TABLE IF NOT EXISTS empleado (
    id_empleado     SERIAL PRIMARY KEY,
    id_usuario      INT NOT NULL UNIQUE REFERENCES usuario(id_usuario) ON DELETE CASCADE,
    codigo_empleado VARCHAR(20) NOT NULL UNIQUE,
    fecha_ingreso   DATE,
    estado_laboral  VARCHAR(20) NOT NULL DEFAULT 'activo'
                    CHECK (estado_laboral IN ('activo','suspendido','retirado')),
    creado_por      INT REFERENCES usuario(id_usuario)
);

-- ---------------------------------------------------------------------
-- 2. CATÁLOGO E INVENTARIO
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS categoria (
    id_categoria   SERIAL PRIMARY KEY,
    nombre         VARCHAR(60) NOT NULL UNIQUE,
    descripcion    VARCHAR(200),
    estado         BOOLEAN   NOT NULL DEFAULT TRUE,
    fecha_creacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tipo_producto (
    id_tipo_producto               SERIAL PRIMARY KEY,
    codigo                         VARCHAR(30) NOT NULL UNIQUE,
    nombre                         VARCHAR(60) NOT NULL,
    requiere_datos_cliente         BOOLEAN NOT NULL DEFAULT FALSE,
    requiere_asignacion_inventario BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS producto (
    id_producto             SERIAL PRIMARY KEY,
    id_categoria            INT NOT NULL REFERENCES categoria(id_categoria),
    id_tipo_producto        INT NOT NULL REFERENCES tipo_producto(id_tipo_producto),
    nombre                  VARCHAR(120) NOT NULL,
    descripcion             TEXT,
    imagen_url              VARCHAR(500),
    precio                  NUMERIC(10,2) NOT NULL CHECK (precio >= 0),
    estado                  VARCHAR(20) NOT NULL DEFAULT 'publicado'
                            CHECK (estado IN ('borrado','publicado','pausado','agotado')),
    permite_compra_multiple BOOLEAN NOT NULL DEFAULT TRUE,
    cantidad_minima         INT NOT NULL DEFAULT 1,
    cantidad_maxima         INT,
    creado_por              INT REFERENCES usuario(id_usuario),
    fecha_creacion          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_actualizacion     TIMESTAMP
);

CREATE TABLE IF NOT EXISTS inventario (
    id_inventario       SERIAL PRIMARY KEY,
    id_producto         INT NOT NULL UNIQUE REFERENCES producto(id_producto) ON DELETE CASCADE,
    cantidad_disponible INT NOT NULL DEFAULT 0 CHECK (cantidad_disponible >= 0),
    cantidad_reservada  INT NOT NULL DEFAULT 0,
    stock_minimo        INT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS cuenta_digital (
    id_cuenta          SERIAL PRIMARY KEY,
    id_producto        INT NOT NULL REFERENCES producto(id_producto),
    correo_cuenta      VARCHAR(120) NOT NULL,
    contrasena_cifrada VARCHAR(255) NOT NULL,
    capacidad_perfiles INT NOT NULL DEFAULT 1,
    estado             VARCHAR(20) NOT NULL DEFAULT 'disponible'
                       CHECK (estado IN ('disponible','ocupada','suspendida','agotada')),
    fecha_expiracion   TIMESTAMP,
    observaciones      TEXT,
    creado_por         INT REFERENCES usuario(id_usuario),
    fecha_creacion     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS perfil_digital (
    id_perfil                 SERIAL PRIMARY KEY,
    id_cuenta                 INT NOT NULL REFERENCES cuenta_digital(id_cuenta),
    nombre_perfil             VARCHAR(60) NOT NULL,
    usuario_perfil            VARCHAR(60),
    contrasena_perfil_cifrada VARCHAR(255),
    estado                    VARCHAR(20) NOT NULL DEFAULT 'disponible'
                              CHECK (estado IN ('disponible','reservado','asignado','bloqueado')),
    fecha_asignacion          TIMESTAMP
);

-- ---------------------------------------------------------------------
-- 3. PROMOCIONES
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS campania_descuento (
    id_campania          SERIAL PRIMARY KEY,
    nombre               VARCHAR(100) NOT NULL,
    porcentaje_descuento NUMERIC(5,2) NOT NULL CHECK (porcentaje_descuento > 0 AND porcentaje_descuento <= 100),
    fecha_inicio         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_fin            TIMESTAMP NOT NULL,
    estado               VARCHAR(20) NOT NULL DEFAULT 'activa' CHECK (estado IN ('activa','inactiva')),
    creado_por           INT REFERENCES usuario(id_usuario)
);

CREATE TABLE IF NOT EXISTS cupon (
    id_cupon    SERIAL PRIMARY KEY,
    id_campania INT NOT NULL REFERENCES campania_descuento(id_campania),
    codigo      VARCHAR(40) NOT NULL UNIQUE,
    limite_usos INT,
    estado      VARCHAR(20) NOT NULL DEFAULT 'activo' CHECK (estado IN ('activo','inactivo')),
    creado_por  INT REFERENCES usuario(id_usuario)
);

CREATE TABLE IF NOT EXISTS cupon_asignado (
    id_cupon_asignado SERIAL PRIMARY KEY,
    id_cupon          INT NOT NULL REFERENCES cupon(id_cupon),
    id_cliente        INT NOT NULL REFERENCES usuario(id_usuario),
    asignado_por      INT REFERENCES usuario(id_usuario),
    fecha_asignacion  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ---------------------------------------------------------------------
-- 4. VENTAS, PAGOS Y ENTREGA
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS venta (
    id_venta                SERIAL PRIMARY KEY,
    numero_venta            VARCHAR(30) NOT NULL UNIQUE,
    id_cliente              INT NOT NULL REFERENCES usuario(id_usuario),
    id_empleado_responsable INT REFERENCES empleado(id_empleado),
    estado                  VARCHAR(30) NOT NULL DEFAULT 'pendiente_pago'
                            CHECK (estado IN ('pendiente_pago','pago_en_revision','pago_confirmado','en_proceso',
                                              'parcialmente_entregada','entregada','cancelada','reembolsada')),
    subtotal                NUMERIC(10,2) NOT NULL DEFAULT 0,
    descuento_total         NUMERIC(10,2) NOT NULL DEFAULT 0,
    total                   NUMERIC(10,2) NOT NULL DEFAULT 0,
    fecha_creacion          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_confirmacion      TIMESTAMP,
    observaciones           TEXT
);
-- APF3: cupón usado en la compra (el descuento ahora SÍ se aplica al total)
ALTER TABLE venta ADD COLUMN IF NOT EXISTS id_cupon INT REFERENCES cupon(id_cupon);

CREATE TABLE IF NOT EXISTS detalle_venta (
    id_detalle                SERIAL PRIMARY KEY,
    id_venta                  INT NOT NULL REFERENCES venta(id_venta) ON DELETE CASCADE,
    id_producto               INT NOT NULL REFERENCES producto(id_producto),
    nombre_producto_snapshot  VARCHAR(120) NOT NULL,
    precio_unitario           NUMERIC(10,2) NOT NULL,
    cantidad                  INT NOT NULL CHECK (cantidad > 0),
    subtotal                  NUMERIC(10,2) NOT NULL,
    descuento                 NUMERIC(10,2) NOT NULL DEFAULT 0,
    total_linea               NUMERIC(10,2) NOT NULL
);

-- Solicitudes de recarga: se registran para gestión humana, sin integración que simule una top-up real.
CREATE TABLE IF NOT EXISTS solicitud_servicio (
    id_solicitud       SERIAL PRIMARY KEY,
    id_detalle         INT NOT NULL UNIQUE REFERENCES detalle_venta(id_detalle) ON DELETE CASCADE,
    tipo_solicitud     VARCHAR(30) NOT NULL,
    datos_solicitud    TEXT NOT NULL,
    estado             VARCHAR(20) NOT NULL DEFAULT 'pendiente'
                       CHECK (estado IN ('pendiente','en_proceso','completada','cancelada')),
    fecha_creacion     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_actualizacion TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ix_solicitud_servicio_estado ON solicitud_servicio (estado);

CREATE TABLE IF NOT EXISTS asignacion_producto (
    id_asignacion    SERIAL PRIMARY KEY,
    id_detalle       INT NOT NULL REFERENCES detalle_venta(id_detalle) ON DELETE CASCADE,
    id_perfil        INT REFERENCES perfil_digital(id_perfil),
    id_cuenta        INT REFERENCES cuenta_digital(id_cuenta),
    estado           VARCHAR(20) NOT NULL DEFAULT 'asignada',
    fecha_asignacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS pago (
    id_pago               SERIAL PRIMARY KEY,
    id_venta              INT NOT NULL REFERENCES venta(id_venta) ON DELETE CASCADE,
    metodo_pago           VARCHAR(30) NOT NULL,
    monto                 NUMERIC(10,2) NOT NULL,
    estado                VARCHAR(20) NOT NULL DEFAULT 'pendiente'
                          CHECK (estado IN ('pendiente','en_revision','aprobado','rechazado','reembolsado')),
    referencia_transaccion VARCHAR(80),
    fecha_pago            TIMESTAMP,
    validado_por          INT REFERENCES usuario(id_usuario),
    fecha_validacion      TIMESTAMP,
    fecha_creacion        TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS comprobante_pago (
    id_comprobante       SERIAL PRIMARY KEY,
    id_pago              INT NOT NULL REFERENCES pago(id_pago) ON DELETE CASCADE,
    url_archivo          VARCHAR(300) NOT NULL,
    nombre_archivo       VARCHAR(200) NOT NULL,
    fecha_subida         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    observacion_revision TEXT
);
ALTER TABLE comprobante_pago ADD COLUMN IF NOT EXISTS tipo_mime VARCHAR(60);

CREATE TABLE IF NOT EXISTS validacion_pago (
    id_validacion        SERIAL PRIMARY KEY,
    id_pago              INT NOT NULL REFERENCES pago(id_pago) ON DELETE CASCADE,
    id_usuario_validador INT NOT NULL REFERENCES usuario(id_usuario),
    resultado            VARCHAR(20) NOT NULL,
    fecha_validacion     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_venta_cliente ON venta (id_cliente);
CREATE INDEX IF NOT EXISTS ix_venta_estado  ON venta (estado);
CREATE INDEX IF NOT EXISTS ix_producto_estado ON producto (estado);

-- ---------------------------------------------------------------------
-- 5. V2: divisiones, catálogo base y tablas comerciales
ALTER TABLE categoria ADD COLUMN IF NOT EXISTS division VARCHAR(32);
UPDATE categoria SET division = CASE
 WHEN lower(nombre) IN ('video','películas','peliculas','series','anime','música','musica','deportes') THEN 'STREAMING_ENTERTAINMENT'
 WHEN lower(nombre) IN ('videojuegos','free fire','roblox','steam y pc','juegos móviles','juegos moviles','tarjetas digitales') THEN 'GAMING_TOPUP'
 WHEN lower(nombre) IN ('inteligencia artificial','diseño','edición de video','edicion de video','educación','educacion','productividad') THEN 'AI_PRODUCTIVITY'
 ELSE 'TECH_SOFTWARE' END WHERE division IS NULL;
ALTER TABLE categoria ALTER COLUMN division SET DEFAULT 'TECH_SOFTWARE';
ALTER TABLE categoria ALTER COLUMN division SET NOT NULL;

ALTER TABLE producto ADD COLUMN IF NOT EXISTS sku VARCHAR(50);
ALTER TABLE producto ADD COLUMN IF NOT EXISTS division VARCHAR(32);
ALTER TABLE producto ADD COLUMN IF NOT EXISTS duracion VARCHAR(80);
ALTER TABLE producto ADD COLUMN IF NOT EXISTS requisitos_compra VARCHAR(600);
ALTER TABLE producto ADD COLUMN IF NOT EXISTS es_demo BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE producto ADD COLUMN IF NOT EXISTS venta_verificada BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE producto ADD COLUMN IF NOT EXISTS precio_referencial BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE producto ADD COLUMN IF NOT EXISTS destacado BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE producto p SET division=COALESCE(c.division,'TECH_SOFTWARE')
 FROM categoria c WHERE c.id_categoria=p.id_categoria AND p.division IS NULL;
UPDATE producto SET division='TECH_SOFTWARE' WHERE division IS NULL;
ALTER TABLE producto ALTER COLUMN division SET DEFAULT 'TECH_SOFTWARE';
ALTER TABLE producto ALTER COLUMN division SET NOT NULL;
ALTER TABLE producto DROP CONSTRAINT IF EXISTS producto_estado_check;
ALTER TABLE producto ADD CONSTRAINT producto_estado_check
 CHECK (estado IN ('borrado','borrador','publicado','pausado','agotado'));
ALTER TABLE producto DROP CONSTRAINT IF EXISTS ck_producto_division;
ALTER TABLE producto ADD CONSTRAINT ck_producto_division
 CHECK (division IN ('STREAMING_ENTERTAINMENT','GAMING_TOPUP','AI_PRODUCTIVITY','TECH_SOFTWARE'));
CREATE UNIQUE INDEX IF NOT EXISTS ux_producto_sku ON producto(sku) WHERE sku IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_producto_division_estado ON producto(division,estado);

ALTER TABLE campania_descuento ADD COLUMN IF NOT EXISTS monto_minimo NUMERIC(10,2) NOT NULL DEFAULT 0;
ALTER TABLE campania_descuento ADD COLUMN IF NOT EXISTS descuento_maximo NUMERIC(10,2);
ALTER TABLE cupon ADD COLUMN IF NOT EXISTS usos_por_cliente INT;
ALTER TABLE cupon ADD COLUMN IF NOT EXISTS requiere_asignacion BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS producto_variante (
 id_variante SERIAL PRIMARY KEY,
 id_producto INT NOT NULL REFERENCES producto(id_producto) ON DELETE CASCADE,
 sku VARCHAR(60) NOT NULL UNIQUE,
 nombre VARCHAR(100) NOT NULL,
 precio NUMERIC(10,2) NOT NULL CHECK(precio>0),
 stock_disponible INT NOT NULL DEFAULT 0 CHECK(stock_disponible>=0),
 estado VARCHAR(20) NOT NULL DEFAULT 'activo' CHECK(estado IN ('activo','inactivo')),
 requisitos VARCHAR(400),
 fecha_creacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(id_producto,nombre)
);
ALTER TABLE detalle_venta ADD COLUMN IF NOT EXISTS id_variante INT REFERENCES producto_variante(id_variante);

ALTER TABLE venta DROP CONSTRAINT IF EXISTS venta_estado_check;
ALTER TABLE venta ADD CONSTRAINT venta_estado_check CHECK
 (estado IN ('pendiente_pago','pago_en_revision','pago_confirmado','observada','en_proceso',
 'parcialmente_entregada','entregada','cancelada','reembolsada'));
ALTER TABLE pago DROP CONSTRAINT IF EXISTS pago_estado_check;
ALTER TABLE pago ADD CONSTRAINT pago_estado_check
 CHECK(estado IN ('pendiente','en_revision','aprobado','observado','rechazado','reembolsado'));
CREATE UNIQUE INDEX IF NOT EXISTS ux_pago_referencia_metodo ON pago(lower(metodo_pago),upper(referencia_transaccion))
 WHERE referencia_transaccion IS NOT NULL AND btrim(referencia_transaccion)<>'';

CREATE TABLE IF NOT EXISTS configuracion_pago(
 metodo_pago VARCHAR(30) PRIMARY KEY CHECK(metodo_pago IN ('yape','plin','transferencia')),
 habilitado BOOLEAN NOT NULL DEFAULT TRUE,
 titular VARCHAR(120), ruta_qr VARCHAR(300), instrucciones VARCHAR(1000),
 modo_prueba BOOLEAN NOT NULL DEFAULT TRUE,
 actualizado_por INT REFERENCES usuario(id_usuario),
 actualizado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
INSERT INTO configuracion_pago(metodo_pago,instrucciones,modo_prueba) VALUES
 ('yape','Modo de demostración. No realices transferencias.',TRUE),
 ('plin','Modo de demostración. No realices transferencias.',TRUE)
ON CONFLICT(metodo_pago) DO NOTHING;

CREATE TABLE IF NOT EXISTS historial_estado_venta(
 id_historial SERIAL PRIMARY KEY,
 id_venta INT NOT NULL REFERENCES venta(id_venta),
 estado_anterior VARCHAR(30), estado_nuevo VARCHAR(30) NOT NULL,
 id_actor INT REFERENCES usuario(id_usuario), nota VARCHAR(500),
 fecha TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ix_historial_estado_venta ON historial_estado_venta(id_venta,fecha);
INSERT INTO historial_estado_venta(id_venta,estado_nuevo,id_actor,nota)
SELECT v.id_venta,v.estado,v.id_cliente,'Estado existente al aplicar V2'
FROM venta v WHERE NOT EXISTS(SELECT 1 FROM historial_estado_venta h WHERE h.id_venta=v.id_venta);

INSERT INTO categoria(nombre,descripcion,division) VALUES
 ('Películas','Películas para productos digitales','STREAMING_ENTERTAINMENT'),
 ('Series','Series para productos digitales','STREAMING_ENTERTAINMENT'),
 ('Anime','Anime para productos digitales','STREAMING_ENTERTAINMENT'),
 ('Deportes','Deportes para productos digitales','STREAMING_ENTERTAINMENT'),
 ('Música','Música para productos digitales','STREAMING_ENTERTAINMENT'),
 ('Free Fire','Free Fire para productos digitales','GAMING_TOPUP'),
 ('Roblox','Roblox para productos digitales','GAMING_TOPUP'),
 ('Steam y PC','Steam y PC para productos digitales','GAMING_TOPUP'),
 ('Juegos móviles','Juegos móviles para productos digitales','GAMING_TOPUP'),
 ('Inteligencia artificial','Inteligencia artificial para productos digitales','AI_PRODUCTIVITY'),
 ('Diseño','Diseño para productos digitales','AI_PRODUCTIVITY'),
 ('Edición de video','Edición de video para productos digitales','AI_PRODUCTIVITY'),
 ('Educación','Educación para productos digitales','AI_PRODUCTIVITY'),
 ('Productividad','Productividad para productos digitales','AI_PRODUCTIVITY'),
 ('Licencias de software','Licencias de software para productos digitales','TECH_SOFTWARE'),
 ('Tecnología','Tecnología para productos digitales','TECH_SOFTWARE')
ON CONFLICT(nombre) DO NOTHING;
INSERT INTO tipo_producto(codigo,nombre,requiere_datos_cliente,requiere_asignacion_inventario) VALUES
 ('CUENTA_PERFIL','Perfil autorizado',FALSE,TRUE),
 ('RECARGA','Solicitud de recarga manual',TRUE,FALSE),
 ('SUSCRIPCION','Suscripción digital',FALSE,TRUE),
 ('TARJETA_DIGITAL','Tarjeta digital',FALSE,TRUE),
 ('LICENCIA_DIGITAL','Licencia digital',FALSE,TRUE)
ON CONFLICT(codigo) DO NOTHING;

INSERT INTO producto(sku,division,id_categoria,id_tipo_producto,nombre,descripcion,imagen_url,precio,estado,
 duracion,requisitos_compra,es_demo,venta_verificada,precio_referencial,destacado,creado_por)
SELECT v.sku,v.division,c.id_categoria,tp.id_tipo_producto,v.nombre,v.descripcion,
 '/resources/images/products/'||lower(v.sku)||'.svg',v.precio,v.estado,NULLIF(v.duracion,''),NULLIF(v.requisitos,''),
 v.es_demo,v.venta_verificada,v.precio_referencial,v.destacado,
 (SELECT id_usuario FROM usuario WHERE correo='admin@datebayo.com')
FROM (VALUES
 ('DH-01','STREAMING_ENTERTAINMENT','Películas','CUENTA_PERFIL','Netflix Perfil','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',12.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,true,0),
 ('DH-02','STREAMING_ENTERTAINMENT','Películas','SUSCRIPCION','Netflix Completa','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',45.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,true,0),
 ('DH-03','STREAMING_ENTERTAINMENT','Series','CUENTA_PERFIL','Max Perfil','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',7.50,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-04','STREAMING_ENTERTAINMENT','Películas','CUENTA_PERFIL','Disney+ Perfil','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',7.50,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-05','STREAMING_ENTERTAINMENT','Películas','CUENTA_PERFIL','Amazon Prime Video','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',8.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-06','STREAMING_ENTERTAINMENT','Anime','CUENTA_PERFIL','Crunchyroll','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',7.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-07','STREAMING_ENTERTAINMENT','Series','CUENTA_PERFIL','ViX Perfil','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',5.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-08','STREAMING_ENTERTAINMENT','Series','SUSCRIPCION','Paramount+','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-09','STREAMING_ENTERTAINMENT','Series','SUSCRIPCION','Apple TV+','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-10','STREAMING_ENTERTAINMENT','Series','SUSCRIPCION','Universal+','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-11','STREAMING_ENTERTAINMENT','Anime','SUSCRIPCION','Anime Onegai','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-12','STREAMING_ENTERTAINMENT','Deportes','SUSCRIPCION','Fanatiz','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-13','STREAMING_ENTERTAINMENT','Deportes','SUSCRIPCION','DGO','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-14','STREAMING_ENTERTAINMENT','Música','CUENTA_PERFIL','Spotify Premium','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',10.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,true,0),
 ('DH-15','STREAMING_ENTERTAINMENT','Música','CUENTA_PERFIL','YouTube Premium','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',7.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-16','STREAMING_ENTERTAINMENT','Música','SUSCRIPCION','YouTube Familiar','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',9.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-17','STREAMING_ENTERTAINMENT','Música','SUSCRIPCION','Apple Music','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-18','STREAMING_ENTERTAINMENT','Música','SUSCRIPCION','Deezer Premium','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-19','STREAMING_ENTERTAINMENT','Música','SUSCRIPCION','Tidal','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-20','GAMING_TOPUP','Free Fire','RECARGA','Pase Booyah','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',6.00,'publicado',NULL,'ID de jugador y región; gestión manual.',false,FALSE,true,false,0),
 ('DH-21','GAMING_TOPUP','Free Fire','RECARGA','Free Fire · 310 diamantes · demo','Demostración académica local; no ejecuta recargas externas ni implica afiliación oficial.',10.50,'publicado',NULL,'ID de jugador y región; gestión manual.',true,FALSE,true,true,5),
 ('DH-22','GAMING_TOPUP','Free Fire','RECARGA','Free Fire · 520 diamantes','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',18.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,true,false,0),
 ('DH-23','GAMING_TOPUP','Free Fire','RECARGA','Free Fire · 2180 diamantes','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',67.50,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,true,false,0),
 ('DH-24','GAMING_TOPUP','Free Fire','RECARGA','Free Fire · Membresía','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-25','GAMING_TOPUP','Roblox','RECARGA','Roblox · 80 Robux','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-26','GAMING_TOPUP','Roblox','RECARGA','Roblox · 400 Robux','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-27','GAMING_TOPUP','Roblox','TARJETA_DIGITAL','Tarjeta digital Roblox','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-28','GAMING_TOPUP','Steam y PC','TARJETA_DIGITAL','Steam Wallet · S/ 10','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-29','GAMING_TOPUP','Steam y PC','TARJETA_DIGITAL','Steam Wallet · S/ 25','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-30','GAMING_TOPUP','Steam y PC','TARJETA_DIGITAL','Dota 2 · saldo compatible','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-31','GAMING_TOPUP','Juegos móviles','RECARGA','Valorant Points','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-32','GAMING_TOPUP','Juegos móviles','RECARGA','Mobile Legends · Diamonds','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-33','GAMING_TOPUP','Juegos móviles','RECARGA','PUBG Mobile · UC','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-34','GAMING_TOPUP','Juegos móviles','RECARGA','Call of Duty · CP','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-35','GAMING_TOPUP','Juegos móviles','RECARGA','Brawl Stars · Gems','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-36','GAMING_TOPUP','Juegos móviles','RECARGA','Clash of Clans · Pass','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'ID de jugador y región; gestión manual.',false,FALSE,false,false,0),
 ('DH-37','AI_PRODUCTIVITY','Inteligencia artificial','SUSCRIPCION','ChatGPT','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',15.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,true,0),
 ('DH-38','AI_PRODUCTIVITY','Diseño','SUSCRIPCION','Canva Pro','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',5.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-39','AI_PRODUCTIVITY','Edición de video','SUSCRIPCION','CapCut Pro','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',13.50,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-40','AI_PRODUCTIVITY','Educación','SUSCRIPCION','Studocu','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',10.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-41','AI_PRODUCTIVITY','Educación','SUSCRIPCION','Scribd','Oferta de proveedor independiente; confirmar disponibilidad y condiciones antes de cada entrega.',10.00,'publicado','1 mes','Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,true,false,0),
 ('DH-42','AI_PRODUCTIVITY','Productividad','SUSCRIPCION','Microsoft 365','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-43','AI_PRODUCTIVITY','Productividad','SUSCRIPCION','Google One','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-44','AI_PRODUCTIVITY','Diseño','SUSCRIPCION','Adobe Creative Cloud','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Entrega manual autorizada; no compartir contraseñas personales.',false,FALSE,false,false,0),
 ('DH-45','TECH_SOFTWARE','Licencias de software','LICENCIA_DIGITAL','Windows 11 · licencia','Borrador: confirmar precio, condiciones y suministro legítimo antes de publicar.',0.00,'borrador',NULL,'Verificar origen, región y canal legítimo.',false,FALSE,false,false,0)
) AS v(sku,division,categoria,tipo,nombre,descripcion,precio,estado,duracion,requisitos,es_demo,venta_verificada,precio_referencial,destacado,stock_demo)
JOIN categoria c ON c.nombre=v.categoria
JOIN tipo_producto tp ON tp.codigo=v.tipo
WHERE NOT EXISTS(SELECT 1 FROM producto old WHERE lower(old.nombre)=lower(v.nombre));

-- Se conservan los registros históricos, pero se excluye del catálogo cualquier servicio de doxeo.
UPDATE producto SET estado='pausado',fecha_actualizacion=CURRENT_TIMESTAMP
WHERE lower(nombre) LIKE '%doxeo%' OR lower(nombre) LIKE '%doxx%';

INSERT INTO inventario(id_producto,cantidad_disponible,cantidad_reservada,stock_minimo)
SELECT p.id_producto,CASE WHEN p.es_demo THEN v.stock ELSE 0 END,0,0
FROM producto p JOIN (VALUES
 ('DH-01',0),
 ('DH-02',0),
 ('DH-03',0),
 ('DH-04',0),
 ('DH-05',0),
 ('DH-06',0),
 ('DH-07',0),
 ('DH-08',0),
 ('DH-09',0),
 ('DH-10',0),
 ('DH-11',0),
 ('DH-12',0),
 ('DH-13',0),
 ('DH-14',0),
 ('DH-15',0),
 ('DH-16',0),
 ('DH-17',0),
 ('DH-18',0),
 ('DH-19',0),
 ('DH-20',0),
 ('DH-21',5),
 ('DH-22',0),
 ('DH-23',0),
 ('DH-24',0),
 ('DH-25',0),
 ('DH-26',0),
 ('DH-27',0),
 ('DH-28',0),
 ('DH-29',0),
 ('DH-30',0),
 ('DH-31',0),
 ('DH-32',0),
 ('DH-33',0),
 ('DH-34',0),
 ('DH-35',0),
 ('DH-36',0),
 ('DH-37',0),
 ('DH-38',0),
 ('DH-39',0),
 ('DH-40',0),
 ('DH-41',0),
 ('DH-42',0),
 ('DH-43',0),
 ('DH-44',0),
 ('DH-45',0)
) AS v(sku,stock) ON p.sku=v.sku
ON CONFLICT(id_producto) DO NOTHING;

-- 5. DATOS INICIALES (solo se insertan si no existen)
-- ---------------------------------------------------------------------
INSERT INTO rol (nombre, descripcion) VALUES
    ('ADMIN',    'Administrador del sistema'),
    ('EMPLEADO', 'Valida pagos y entrega productos'),
    ('CLIENTE',  'Compra productos digitales')
ON CONFLICT (nombre) DO NOTHING;

INSERT INTO usuario (nombres, apellidos, correo, password_hash, telefono, dni, estado) VALUES
    ('Administrador', 'Datebayo', 'admin@datebayo.com',
     'pbkdf2$120000$mC8bpS7gw9dE9GETyPHiEw==$2/UFDYNpnL3yS5ZDwApv0Tiy38Rm1L6cugzf1oKUiZo=', '999000001', NULL, 'activo'),
    ('Elena', 'Soto Rivas', 'empleado@datebayo.com',
     'pbkdf2$120000$5Ot6D713vvIaLjCZ33xvzA==$W68Yvw24xX9IJtIma5luP7PY8GSjvG43ipjUNH5oy18=', '999000002', NULL, 'activo'),
    ('Carlos', 'Mendoza Quispe', 'cliente@datebayo.com',
     'pbkdf2$120000$OPZ3tzyrnrSUNV/M9t7jiw==$h9QLE1OT8NQA1zaGI3iDxIx+UfiBhHXa+H8BOPcxRx4=', '999000003', NULL, 'activo')
ON CONFLICT (correo) DO NOTHING;

INSERT INTO usuario_rol (id_usuario, id_rol)
SELECT u.id_usuario, r.id_rol FROM usuario u JOIN rol r
  ON (u.correo = 'admin@datebayo.com'    AND r.nombre = 'ADMIN')
  OR (u.correo = 'empleado@datebayo.com' AND r.nombre = 'EMPLEADO')
  OR (u.correo = 'cliente@datebayo.com'  AND r.nombre = 'CLIENTE')
ON CONFLICT DO NOTHING;

INSERT INTO empleado (id_usuario, codigo_empleado, fecha_ingreso, estado_laboral, creado_por)
SELECT e.id_usuario, 'EMP-001', CURRENT_DATE, 'activo', a.id_usuario
FROM usuario e, usuario a
WHERE e.correo = 'empleado@datebayo.com' AND a.correo = 'admin@datebayo.com'
ON CONFLICT (id_usuario) DO NOTHING;

-- Categorías y divisiones insertadas por el bloque V2.


-- Tipos de producto insertados por el bloque V2.


-- Los productos de streaming se mantienen sin credenciales inventadas. El administrador debe cargar
-- inventario real autorizado; DATEBAYO_CREDENTIALS_KEY cifra los secretos antes de almacenarlos.

INSERT INTO inventario (id_producto, cantidad_disponible, cantidad_reservada, stock_minimo)
SELECT p.id_producto,
       COALESCE((SELECT COUNT(*) FROM perfil_digital pd JOIN cuenta_digital cd ON cd.id_cuenta = pd.id_cuenta
                 WHERE cd.id_producto = p.id_producto AND pd.estado = 'disponible'), 0),
       0, 0
FROM producto p
ON CONFLICT (id_producto) DO NOTHING;



-- Campaña y cupón de ejemplo (para probar el descuento en el carrito)
INSERT INTO campania_descuento (nombre, porcentaje_descuento, fecha_inicio, fecha_fin, estado, creado_por)
SELECT 'Lanzamiento Datebayo Hub', 10, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '365 days', 'activa',
       (SELECT id_usuario FROM usuario WHERE correo = 'admin@datebayo.com')
WHERE NOT EXISTS (SELECT 1 FROM campania_descuento);

INSERT INTO cupon (id_campania, codigo, limite_usos, estado, creado_por)
SELECT c.id_campania, 'DATEBAYO10', NULL, 'activo', (SELECT id_usuario FROM usuario WHERE correo = 'admin@datebayo.com')
FROM campania_descuento c WHERE c.nombre = 'Lanzamiento Datebayo Hub'
ON CONFLICT (codigo) DO NOTHING;

COMMIT;