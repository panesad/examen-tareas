CREATE TABLE clientes (
    id INT NOT NULL,
    region INT NOT NULL,
    nombre VARCHAR(80) NOT NULL,
    supervisor_id INT NULL,
    supervisor_region INT NULL,
    PRIMARY KEY (id, region),
    UNIQUE KEY uq_nombre_region (nombre, region),
    CONSTRAINT fk_supervisor FOREIGN KEY (supervisor_id, supervisor_region)
        REFERENCES clientes (id, region)
);
CREATE TABLE pedidos (
    id INT PRIMARY KEY,
    cliente_id INT NOT NULL,
    cliente_region INT NOT NULL,
    importe DECIMAL(10,2) NOT NULL,
    CONSTRAINT fk_pedido_cliente FOREIGN KEY (cliente_id, cliente_region)
        REFERENCES clientes (id, region)
);
INSERT INTO clientes (id, region, nombre) VALUES (1, 10, 'Ana'), (2, 10, 'Luis');
INSERT INTO pedidos VALUES (1, 1, 10, 25.50), (2, 2, 10, 40.00);
