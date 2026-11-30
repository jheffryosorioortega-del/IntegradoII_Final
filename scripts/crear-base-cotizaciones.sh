#!/usr/bin/env bash
# Crea el usuario y la base de COTIZACIONES en un PostgreSQL de Docker que ya tiene datos.
#
# Por qué existe: docker/postgres/init-bases.sh solo se ejecuta cuando el volumen de datos está VACÍO (la primera vez).
# En un servidor que ya funciona hay que crear a mano la base nueva. Este script lo hace, y es seguro repetirlo:
# si el usuario o la base ya existen, no hace nada. No toca las otras bases.
#
# Uso (en el servidor, desde la carpeta del proyecto, con COTIZACIONES_DB_PASSWORD ya puesta en el .env):
#     ./scripts/crear-base-cotizaciones.sh
set -euo pipefail
cd "$(dirname "$0")/.."

# Misma regla que el resto de scripts: usa los archivos de Compose de producción salvo que el entorno ya defina otros.
export COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml:docker-compose.prod.yml}"
export COMPOSE_PATH_SEPARATOR="${COMPOSE_PATH_SEPARATOR:-:}"

# La clave se lee del .env SIN ejecutarlo (así un símbolo raro en otra variable no se interpreta como comando).
CLAVE="$(grep -E '^COTIZACIONES_DB_PASSWORD=' .env | head -n1 | cut -d= -f2- | tr -d '\r')"
[ -n "$CLAVE" ] || { echo "Falta COTIZACIONES_DB_PASSWORD en el archivo .env"; exit 1; }

# La clave viaja por la entrada estándar como variable de psql (:'clave' la escapa y la entrecomilla): no queda en el historial.
docker compose exec -T postgres psql -v ON_ERROR_STOP=1 --username postgres --dbname postgres -v clave="$CLAVE" <<'EOSQL'
SELECT 'CREATE ROLE sgp_cotizaciones_app LOGIN PASSWORD ' || quote_literal(:'clave')
 WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'sgp_cotizaciones_app') \gexec
SELECT 'CREATE DATABASE sgp_cotizaciones OWNER sgp_cotizaciones_app ENCODING ''UTF8'' TEMPLATE template0'
 WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'sgp_cotizaciones') \gexec
REVOKE ALL ON DATABASE sgp_cotizaciones FROM PUBLIC;
GRANT CONNECT ON DATABASE sgp_cotizaciones TO sgp_cotizaciones_app;
EOSQL

echo "Listo: usuario sgp_cotizaciones_app y base sgp_cotizaciones disponibles."