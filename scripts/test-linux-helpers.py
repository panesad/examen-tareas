#!/usr/bin/env python3
"""Local PTY test using controlled test commands only; no student shell or Podman."""
import base64, io, json, os, selectors, subprocess, sys, tarfile, tempfile, time
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as temporary:
    base=Path(temporary);work=base/'trabajo';work.mkdir()
    wrapper=base/'terminal.py'
    wrapper.write_text((ROOT/'containers/linux/terminal.py').read_text().replace("'/home/alumno/trabajo'",repr(str(work))).replace("'/home/alumno/.bash_history'",repr(str(base/'history'))))
    process=subprocess.Popen([sys.executable,'-I','-B',str(wrapper)],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    captured=b''
    def send(text):
        process.stdin.write((json.dumps({'data':base64.b64encode(text.encode()).decode()})+'\n').encode());process.stdin.flush()
    def until(marker):
        global captured
        deadline=time.monotonic()+5
        with selectors.DefaultSelector() as selector:
            selector.register(process.stdout,selectors.EVENT_READ)
            while marker not in captured:
                assert time.monotonic()<deadline, captured
                if not selector.select(.2):continue
                data=os.read(process.stdout.fileno(),8192);assert data,captured;captured+=data
    try:
        until(b'$ ')
        process.stdin.write(b'{"rows":30,"cols":90}\n');process.stdin.flush()
        send("printf '__PTY_%s__\\n' OK; stty size; printf 'respuesta' > resultado.txt; chmod 600 resultado.txt\n")
        until(b'__PTY_OK__');until(b'30 90')
        # Ctrl+C must interrupt the foreground command and leave the shell usable.
        send('sleep 20\n');time.sleep(.1);send('\x03');send("printf '__INT_%s__\\n' OK\n");until(b'__INT_OK__')
        assert (work/'resultado.txt').read_text()=='respuesta'
        (work/'enlace').symlink_to('/etc/passwd')
        (work/'oculto.txt').write_text('extra')
        archive=base/'archive.py';archive.write_text((ROOT/'containers/linux/archive.py').read_text().replace("'/home/alumno/trabajo'",repr(str(work))))
        result=subprocess.run([sys.executable,'-I','-B',str(archive)],capture_output=True,timeout=5,check=True)
        with tarfile.open(fileobj=io.BytesIO(result.stdout)) as tar:
            assert tar.extractfile('resultado.txt').read()==b'respuesta'
            assert tar.getmember('resultado.txt').mode==0o600
            assert tar.getmember('enlace').issym() and tar.getmember('enlace').size==0
        send('exit\n');process.wait(timeout=5)
    finally:
        if process.poll() is None:process.kill();process.wait()
print('OK: PTY real, resize, escritura, permisos, Ctrl+C y exportación de enlaces sin leer su destino.')
