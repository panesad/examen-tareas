-- Estado inicial de una tarea SQL. Cada alumno obtiene su propia copia.
-- No incluyas CREATE DATABASE ni USE: la aplicación selecciona la base privada.
CREATE TABLE departamentos (
    id INT PRIMARY KEY,
    nombre VARCHAR(80) NOT NULL UNIQUE,
    ciudad VARCHAR(80) NOT NULL
) ENGINE=InnoDB;
CREATE TABLE empleados (
    id INT PRIMARY KEY,
    nombre VARCHAR(80) NOT NULL,
    departamento_id INT NOT NULL,
    salario DECIMAL(9,2) NOT NULL,
    fecha_alta DATE NOT NULL,
    FOREIGN KEY (departamento_id) REFERENCES departamentos(id)
) ENGINE=InnoDB;
INSERT INTO departamentos (id,nombre,ciudad) VALUES
    (1,'Informática','Madrid'),
    (2,'Administración','Alcalá de Henares'),
    (3,'Comercial','Madrid');
INSERT INTO empleados (id,nombre,departamento_id,salario,fecha_alta) VALUES
    (1,'Ana',1,28000.00,'2022-09-01'),
    (2,'Luis',1,32000.00,'2020-01-15'),
    (3,'Marta',2,26000.00,'2023-03-10'),
    (4,'Pedro',3,30000.00,'2021-06-20'),
    (5,'Lucía',3,29000.00,'2024-02-01');
