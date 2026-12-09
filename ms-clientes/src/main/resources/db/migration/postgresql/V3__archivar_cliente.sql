-- ms-clientes - Archivar clientes - PostgreSQL
-- Un cliente archivado deja de salir en la lista del panel, pero conserva su historial (solicitudes y cotizaciones) y sigue
-- ocupando su DNI y su teléfono (así no se vuelve a registrar por error). Se puede restaurar. Los clientes que ya existen
-- quedan como activos (FALSE).
ALTER TABLE cliente ADD COLUMN archivado BOOLEAN NOT NULL DEFAULT FALSE;
