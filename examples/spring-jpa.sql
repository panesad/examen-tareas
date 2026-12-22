CREATE TABLE productos (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 nombre VARCHAR(80) NOT NULL,
 precio DECIMAL(10,2) NOT NULL
) ENGINE=InnoDB;
INSERT INTO productos(nombre,precio) VALUES ('Teclado',25.50),('Ratón',12.00);
