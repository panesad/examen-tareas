#!/usr/bin/env python3
"""Checks the exact launchers with isolated Python, without requiring Podman."""
import json,pathlib,subprocess,sys,tempfile,os
root=pathlib.Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory(prefix='python-modules-') as tmp:
    folder=pathlib.Path(tmp);project=folder/'submission';project.mkdir()
    (project/'persona.py').write_text('class Persona:\n    def __init__(self, nombre): self.nombre = nombre\n',encoding='utf8')
    (project/'datos.py').write_text('def saludo(persona):\n    return "Hola " + persona.nombre\n',encoding='utf8')
    (project/'main.py').write_text('from persona import Persona\nfrom datos import saludo\nprint(saludo(Persona("Ana")))\n',encoding='utf8')
    def launcher(name,args=(),stdin=''):
        target=folder/name;target.write_text((root/'containers/python'/name).read_text().replace('/submission',str(project)),encoding='utf8')
        return subprocess.run([sys.executable,'-I','-B',str(target),*args],input=stdin,text=True,capture_output=True,timeout=10,env={**os.environ,'PYTHONPATH':'/no-debe-usarse'})
    result=launcher('program.py');assert result.returncode==0,result.stderr;assert result.stdout=='Hola Ana\n'
    (project/'datos.py').write_text('def pedir():\n    return input("Nombre: ")\n',encoding='utf8')
    (project/'main.py').write_text('from datos import pedir\nprint("Hola " + pedir())\n',encoding='utf8')
    result=launcher('interactive.py',['token-test'],'Eva\n');assert result.returncode==0,result.stderr;assert '\x1eEXAM:token-test\x1f' in result.stdout and 'Hola Eva' in result.stdout
    (project/'datos.py').write_text('def error(:\n',encoding='utf8');(project/'main.py').write_text('raise RuntimeError("No se debe ejecutar al analizar")\n',encoding='utf8')
    analyzer=folder/'analysis.py';analyzer.write_text((root/'src/main/resources/analysis/analyze.py').read_text().replace('/submission',str(project)),encoding='utf8')
    result=subprocess.run([sys.executable,'-I','-B',str(analyzer)],text=True,capture_output=True,timeout=10);assert result.returncode==0,result.stderr
    errors=json.loads(result.stdout)['diagnostics'];assert len(errors)==1 and errors[0]['file']=='datos.py' and errors[0]['line']==1,errors
    assert not list(project.glob('__pycache__'))
print('OK: imports entre módulos, POO, input interactivo en módulos y análisis de todos los archivos sin ejecución.')
