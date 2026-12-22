#!/usr/bin/env python3
"""Export work only. Do not follow links, devices or FIFOs. Buffer before stdout."""
import io, os, stat, sys, tarfile
LIMIT = 10 * 1024 * 1024
count, total = 0, 0
result = io.BytesIO()
def walk(directory, prefix, tar):
    global count, total
    for name in sorted(os.listdir(directory)):
        count += 1
        if count > 1000: raise ValueError('Máximo 1000 archivos y carpetas.')
        path = prefix + name
        if len(path) > 240 or any(ord(c) < 32 or c == '\\' for c in path):
            raise ValueError('Nombre no permitido en la entrega: ' + repr(path))
        info = os.stat(name, dir_fd=directory, follow_symlinks=False)
        entry = tarfile.TarInfo(path)
        entry.mode, entry.mtime = stat.S_IMODE(info.st_mode) & 0o777, int(info.st_mtime)
        entry.uid = entry.gid = 1001
        if stat.S_ISLNK(info.st_mode):
            entry.type, entry.linkname = tarfile.SYMTYPE, os.readlink(name, dir_fd=directory)
            if len(entry.linkname) > 1024: raise ValueError('Enlace demasiado largo.')
            tar.addfile(entry)
        elif stat.S_ISDIR(info.st_mode):
            entry.type = tarfile.DIRTYPE
            tar.addfile(entry)
            child = os.open(name, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW, dir_fd=directory)
            try: walk(child, path + '/', tar)
            finally: os.close(child)
        elif stat.S_ISREG(info.st_mode):
            handle = os.open(name, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK, dir_fd=directory)
            with os.fdopen(handle, 'rb') as stream:
                actual = os.fstat(stream.fileno())
                if not stat.S_ISREG(actual.st_mode): raise ValueError('El archivo ha cambiado. Detén el programa y envía de nuevo.')
                total += actual.st_size
                if total > LIMIT: raise ValueError('Máximo 10 MiB por laboratorio.')
                entry.size = actual.st_size
                tar.addfile(entry, stream)
        else:
            raise ValueError('No se entregan dispositivos, sockets ni tuberías: ' + path)
try:
    fd = os.open('/home/alumno/trabajo', os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    try:
        with tarfile.open(fileobj=result, mode='w', format=tarfile.PAX_FORMAT) as archive: walk(fd, '', archive)
    finally: os.close(fd)
    sys.stdout.buffer.write(result.getvalue())
except (OSError, ValueError) as error:
    print(str(error), file=sys.stderr)
    sys.exit(2)
