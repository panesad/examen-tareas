#!/usr/bin/env python3
"""Configuración SMTP local; nunca imprime ni prueba enviando la contraseña."""
from pathlib import Path
import getpass,os,tempfile

def prop(value):
    out=''
    for c in value:
        if c in '\\:=#! ':out+='\\'+c
        elif c=='\n':out+='\\n'
        elif c=='\r':out+='\\r'
        elif ord(c)>126 or ord(c)<32:
            encoded=c.encode('utf-16-be')
            out+=''.join('\\u%04x'%int.from_bytes(encoded[i:i+2],'big') for i in range(0,len(encoded),2))
        else:out+=c
    return out

def ask(label,default=''):
    value=input(label+(' ['+default+']' if default else '')+': ').strip()
    return value or default

def main():
    os.chdir(Path(__file__).resolve().parent.parent)
    target=Path('config/mail.properties')
    if target.exists() and input('Ya existe configuración. ¿Sustituirla? Escribe SI: ')!='SI':return
    host=ask('Servidor SMTP','smtp.educa.madrid.org')
    mode=ask('Seguridad: SSL o STARTTLS','SSL').upper()
    if mode not in ('SSL','STARTTLS'):raise ValueError('Seguridad no válida')
    port=int(ask('Puerto','465' if mode=='SSL' else '587'))
    if not 1<=port<=65535:raise ValueError('Puerto no válido')
    user=ask('Usuario SMTP (EducaMadrid: identificador sin @educa.madrid.org)')
    sender=ask('Dirección remitente',user+'@educa.madrid.org' if '@'not in user else user)
    if not user or '@'not in sender or any(c in host+user+sender for c in '\r\n'):raise ValueError('Datos no válidos')
    password=getpass.getpass('Contraseña SMTP (no se muestra): ')
    if not password:raise ValueError('Contraseña vacía')
    values={'host':host,'port':str(port),'ssl':str(mode=='SSL').lower(),'username':user,'from':sender,'password':password}
    target.parent.mkdir(parents=True,exist_ok=True)
    fd,name=tempfile.mkstemp(dir=target.parent,prefix='.mail-')
    try:
        with os.fdopen(fd,'w',encoding='ascii')as f:f.write('\n'.join(k+'='+prop(v)for k,v in values.items())+'\n')
        os.chmod(name,0o600);os.replace(name,target)
    finally:
        if os.path.exists(name):os.unlink(name)
    print('Configuración guardada. Reinicia la aplicación. No se ha enviado ningún correo.')
    if os.geteuid()==0:print('Asigna config/mail.properties al usuario que ejecuta la aplicación.')

if __name__=='__main__':
    try:main()
    except (ValueError,OSError,EOFError,KeyboardInterrupt)as e:raise SystemExit('No se completó la configuración: '+str(e))
