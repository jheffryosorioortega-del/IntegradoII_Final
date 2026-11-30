-- ms-cotizaciones · PostgreSQL 16 · creación de la base y del usuario del servicio
-- Ejecutar con un usuario administrador (postgres):  psql -U postgres -f postgres_cotizaciones.sql
-- Antes de ejecutar, cambia CAMBIAR_CLAVE por la clave real (la misma de COTIZACIONES_DB_PASSWORD en .env).

CREATE ROLE sgp_cotizaciones_app LOGIN PASSWORD 'CAMBIAR_CLAVE';

-- La base pertenece al usuario del servicio: Flyway necesita crear tablas dentro de ella.
CREATE DATABASE sgp_cotizaciones OWNER sgp_cotizaciones_app ENCODING 'UTF8';

-- Nadie más (rol PUBLIC) puede conectarse a esta base.
REVOKE ALL ON DATABASE sgp_cotizaciones FROM PUBLIC;
GRANT CONNECT ON DATABASE sgp_cotizaciones TO sgp_cotizaciones_app;
