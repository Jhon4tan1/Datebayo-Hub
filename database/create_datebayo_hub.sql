-- Ejecutar conectado a la base de mantenimiento `postgres`, una sola vez.
-- No borra ni modifica bases existentes. El usuario que ejecute el comando
-- será propietario de la nueva base.
CREATE DATABASE datebayo_hub
    WITH ENCODING = 'UTF8'
         TEMPLATE = template0;
