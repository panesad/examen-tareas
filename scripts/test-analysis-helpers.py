#!/usr/bin/env python3
"""Comprueba los analizadores reales sin ejecutar los programas de ejemplo."""
from pathlib import Path
import tempfile,subprocess,json,sys
root=Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory(prefix='analysis-helper-') as temp:
 base=Path(temp);main=base/'main.py';marker=base/'NO_DEBE_EXISTIR'
 source=(root/'src/main/resources/analysis/analyze.py').read_text().replace("'/submission/main.py'",repr(str(main)))
 helper=base/'analyze.py';helper.write_text(source)
 main.write_text("from pathlib import Path\nPath("+repr(str(marker))+").write_text('ejecutado')\n")
 report=json.loads(subprocess.check_output([sys.executable,'-I','-B',str(helper)]));assert report['diagnostics']==[] and not marker.exists()
 main.write_text('if True\n    print(1)\n');report=json.loads(subprocess.check_output([sys.executable,'-I','-B',str(helper)]));error=report['diagnostics'][0];assert error['line']==1 and error['from']>=0
 main.write_text('return 42\n');assert json.loads(subprocess.check_output([sys.executable,'-I','-B',str(helper)]))['diagnostics']
 sources=base/'examen';sources.mkdir();work=base/'classes';work.mkdir()
 (sources/'Main.java').write_text('package examen; class Main { public static void main(String[] args)throws Exception {java.nio.file.Files.writeString(java.nio.file.Path.of("'+str(marker)+'"),"ejecutado");} }')
 (sources/'Other.java').write_text('package examen; class Other { int n = desconocida; }')
 source=(root/'src/main/resources/analysis/AnalyzeJava.java').read_text().replace('/submission/examen',str(sources)).replace('"/work"','"'+str(work)+'"')
 java=base/'AnalyzeJava.java';java.write_text(source)
 report=json.loads(subprocess.check_output(['java',str(java)],timeout=25));error=report['diagnostics'][0];assert error['file']=='Other.java' and error['from']>=0 and error['to']>error['from'] and not marker.exists()
 (sources/'Other.java').write_text('package examen; class Other { int n = 1; }')
 report=json.loads(subprocess.check_output(['java',str(java)],timeout=25));assert report['diagnostics']==[] and not marker.exists()
print('OK: compilador Java y compile Python reales; posiciones de error y ningún código de alumno ejecutado.')
