#!/usr/bin/env python3
from pathlib import Path
from zipfile import ZipFile
import os
root=Path(__file__).resolve().parent.parent
jars=[root/'target/examen-tareas-3.5.0.jar',root/'dist/examen-tareas-3.5.0.jar']
jar=next((p for p in jars if p.is_file()),None)
if jar is None:raise SystemExit('Compila primero o conserva el JAR 3.5.0 incluido en dist/.')
with ZipFile(jar) as archive:
    candidates=[p for p in archive.namelist() if p.startswith('BOOT-INF/lib/mysql-connector-j-') and p.endswith('.jar')]
    if len(candidates)!=1:raise SystemExit('No se encontró el controlador JDBC en el JAR de la aplicación.')
    info=archive.getinfo(candidates[0])
    if info.file_size>16*1024*1024:raise SystemExit('Controlador JDBC demasiado grande.')
    target=root/'containers/java/vendor/mysql-connector-j.jar';target.parent.mkdir(parents=True,exist_ok=True)
    temporary=target.with_suffix('.tmp');temporary.write_bytes(archive.read(info));os.replace(temporary,target)
print('JDBC preparado a partir del controlador incluido en la aplicación.')
