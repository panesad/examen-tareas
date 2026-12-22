#!/usr/bin/env python3
"""PTY bridge: JSON lines on stdin; terminal bytes on stdout. No host terminal."""
import base64, errno, fcntl, json, os, pty, select, signal, struct, sys, termios
pid, fd = pty.fork()
if pid == 0:
    os.chdir('/home/alumno/trabajo')
    os.environ.update(TERM='xterm-256color', PS1=r'\u@linux:\w\$ ', HISTFILE='/home/alumno/.bash_history')
    os.execv('/bin/bash', ['bash', '--noprofile', '--rcfile', '/opt/bashrc', '-i'])
buffer = b''
try:
    while True:
        ready, _, _ = select.select([fd, 0], [], [])
        if fd in ready:
            try:
                data = os.read(fd, 8192)
            except OSError as exc:
                if exc.errno == errno.EIO: break
                raise
            if not data: break
            sys.stdout.buffer.write(data)
            sys.stdout.buffer.flush()
        if 0 in ready:
            data = os.read(0, 8192)
            if not data: break
            buffer += data
            if len(buffer) > 65536: raise ValueError('input too long')
            while b'\n' in buffer:
                line, buffer = buffer.split(b'\n', 1)
                msg = json.loads(line)
                if 'data' in msg:
                    data = base64.b64decode(msg['data'], validate=True)
                    if len(data) > 8192: raise ValueError('input too long')
                    while data:
                        data = data[os.write(fd, data):]
                else:
                    rows, cols = int(msg['rows']), int(msg['cols'])
                    if not (5 <= rows <= 100 and 20 <= cols <= 300): raise ValueError('size')
                    fcntl.ioctl(fd, termios.TIOCSWINSZ, struct.pack('HHHH', rows, cols, 0, 0))
except BrokenPipeError:
    pass
finally:
    os.close(fd)
    try: os.kill(pid, signal.SIGHUP)
    except ProcessLookupError: pass
