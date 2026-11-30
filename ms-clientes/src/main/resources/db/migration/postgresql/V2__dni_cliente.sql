-- ms-clientes - DNI del cliente - PostgreSQL
-- El DNI identifica a la persona: UNIQUE impide registrar dos veces al mismo DNI, aunque dos peticiones lleguen a la vez
-- (la revision en el codigo sola no lo garantiza). Es opcional (NULL) porque los clientes anteriores no lo tienen y las
-- empresas se identifican por RUC; PostgreSQL admite varios NULL en una columna UNIQUE.
-- El CHECK repite la regla de la aplicacion: exactamente 8 digitos y no todos ceros.
ALTER TABLE cliente ADD COLUMN dni VARCHAR(8);
ALTER TABLE cliente ADD CONSTRAINT uk_cliente_dni UNIQUE (dni);
ALTER TABLE cliente ADD CONSTRAINT ck_cliente_dni CHECK (dni IS NULL OR (dni ~ '^[0-9]{8}$' AND dni <> '00000000'));
