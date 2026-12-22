#!/usr/bin/env python3
"""Container loopback -> one execution-scoped Unix socket. No route to host TCP or Internet."""
import os, socket, threading
PATH=os.environ['AULA_DB_SOCKET']
slots=threading.BoundedSemaphore(2)
def relay(local):
    remote=None
    try:
        remote=socket.socket(socket.AF_UNIX,socket.SOCK_STREAM);remote.connect(PATH)
        stopped=threading.Event()
        def pump(a,b):
            try:
                while not stopped.is_set():
                    data=a.recv(8192)
                    if not data:break
                    b.sendall(data)
            except OSError:pass
            finally:
                stopped.set()
                for peer in (local,remote):
                    try:peer.shutdown(socket.SHUT_RDWR)
                    except OSError:pass
        back=threading.Thread(target=pump,args=(remote,local),daemon=True);back.start()
        pump(local,remote);back.join(timeout=1)
    except OSError:pass
    finally:
        local.close()
        if remote:remote.close()
        slots.release()
with socket.socket(socket.AF_INET,socket.SOCK_STREAM) as listener:
    listener.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1)
    listener.bind(('127.0.0.1',int(os.environ['AULA_DB_PORT'])));listener.listen(2)
    with open('/tmp/aula-db-ready','w') as ready:ready.write('ready')
    while True:
        local,_=listener.accept()
        if not slots.acquire(blocking=False):local.close();continue
        threading.Thread(target=relay,args=(local,),daemon=True).start()
