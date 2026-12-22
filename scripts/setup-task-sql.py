#!/usr/bin/env python3
"""Prepara un coordinador aislado para las bases privadas de esta instalación."""
import argparse,os,re,secrets,subprocess,pathlib,sys

EXTRA="CREATE VIEW,SHOW VIEW,CREATE ROUTINE,ALTER ROUTINE,EXECUTE"

def setup(upgrade=False):
    target=pathlib.Path(os.environ.get('TASK_SQL_CREDENTIALS_FILE','config/task-sql.properties')).resolve()
    if not upgrade and target.exists(): raise RuntimeError('Ya existe '+str(target)+'. No se ha cambiado nada. No regeneres estas credenciales con la app en marcha.')
    command=([] if os.geteuid()==0 else ['sudo'])+['mysql','--protocol=socket','--batch','--skip-column-names']
    probe=subprocess.run(command,input='SELECT VERSION(), @@GLOBAL.partial_revokes;\n',text=True,capture_output=True)
    if probe.returncode: raise RuntimeError('No se pudo acceder mediante mysql local. Comprueba MySQL 8 y la autenticación local de root.')
    version,partial=probe.stdout.strip().split('\t')
    if 'MariaDB' in version or int(version.split('.')[0])<8: raise RuntimeError('Se requiere MySQL 8 o posterior, no MariaDB.')
    if partial!='0': raise RuntimeError('Este instalador requiere partial_revokes=OFF para limitar los permisos al prefijo de esta instalación. No se ha cambiado nada.')
    if upgrade:
        if not target.is_file(): raise RuntimeError('No se encuentra el archivo del coordinador: '+str(target))
        settings=dict(line.split('=',1) for line in target.read_text(encoding='ascii').splitlines() if '=' in line)
        prefix=settings.get('prefix','')
        user=settings.get('user','')
        if not re.fullmatch(r'et[a-f0-9]{8}',prefix) or user!=prefix+'admin':
            raise RuntimeError('Usa el archivo del coordinador de la instalación principal.')
        result=subprocess.run(command,input=f"GRANT {EXTRA} ON `{prefix}%`.* TO '{user}'@'localhost' WITH GRANT OPTION;\n",text=True,capture_output=True)
        if result.returncode: raise RuntimeError('MySQL no pudo ampliar los permisos del coordinador.')
        print('Permisos SQL ampliados para las bases privadas de esta instalación.')
        return
    prefix='et'+secrets.token_hex(4);user=prefix+'admin';password=secrets.token_hex(24)
    sql=f"CREATE USER '{user}'@'localhost' IDENTIFIED BY '{password}' WITH MAX_USER_CONNECTIONS 12;\nGRANT CREATE USER ON *.* TO '{user}'@'localhost';\nGRANT SELECT,INSERT,UPDATE,DELETE,CREATE,ALTER,DROP,INDEX,REFERENCES,{EXTRA} ON `{prefix}%`.* TO '{user}'@'localhost' WITH GRANT OPTION;\n"
    result=subprocess.run(command,input=sql,text=True,capture_output=True)
    if result.returncode: raise RuntimeError('MySQL no pudo crear el coordinador. No se ha guardado el archivo de credenciales. Revisa la administración local.')
    target.parent.mkdir(parents=True,exist_ok=True)
    fd=os.open(target,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
    with os.fdopen(fd,'w',encoding='ascii') as f: f.write('prefix='+prefix+'\nuser='+user+'\npassword='+password+'\n')
    print('Coordinador preparado. Credenciales guardadas en '+str(target)+'. Reinicia la app y carga el script inicial de cada tarea SQL.')
    if os.geteuid()==0: print('El archivo pertenece a root: asigna su propietario al usuario que ejecutará la aplicación antes de arrancarla.')

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--upgrade',action='store_true',help='Amplía los permisos del coordinador existente sin regenerar las credenciales.')
    args=parser.parse_args()
    try: setup(args.upgrade)
    except (RuntimeError,OSError,ValueError) as e: print('Error: '+str(e),file=sys.stderr);sys.exit(1)
