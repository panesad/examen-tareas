#!/usr/bin/env python3
"""Integración contra el JAR final, sin ejecutar Podman ni enviar correo."""
from pathlib import Path
import tempfile,subprocess,urllib.request,urllib.parse,urllib.error,http.cookiejar,json,time
ROOT=Path(__file__).resolve().parents[1]
ADMIN_PROPERTIES='passwordHash=$2a$10$Pdq.HW9q5MIoJ1DNAmsqJ.5vtEJoqz.Mw3vuKEaA03roE3UnX3I9C\n'
with tempfile.TemporaryDirectory(prefix='exam260-http-') as directory:
 base=Path(directory);(base/'config').mkdir();(base/'config/admin.properties').write_text(ADMIN_PROPERTIES)
 log=open(base/'server.log','w');server=subprocess.Popen(['java','-jar',str(ROOT/'target/examen-tareas-2.7.1.jar'),'--server.port=18083','--server.address=127.0.0.1'],cwd=base,stdout=log,stderr=log)
 url='http://127.0.0.1:18083'
 def client():return urllib.request.build_opener(urllib.request.ProxyHandler({}),urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
 admin,student=client(),client()
 def request(c,path,value=None,method='GET',headers=None):
  data=None if value is None else json.dumps(value).encode()
  with c.open(urllib.request.Request(url+path,data=data,method=method,headers={'Content-Type':'application/json',**(headers or {})}),timeout=10) as r:return r.read()
 def token(c):
  t=json.loads(request(c,'/api/csrf'));return {t['headerName']:t['token']},t
 def post(c,path,value,method='POST'):
  h,_=token(c);return json.loads(request(c,path,value,method,h))
 try:
  for i in range(100):
   try:request(admin,'/entry.html');break
   except urllib.error.URLError:
    if server.poll() is not None:raise AssertionError((base/'server.log').read_text())
    time.sleep(.15)
  else:raise AssertionError('No arrancó')
  headers,t=token(admin);form=urllib.parse.urlencode({'username':'admin','password':'test-only-password',t['parameterName']:t['token']}).encode()
  with admin.open(urllib.request.Request(url+'/admin/login',data=form,headers={'Content-Type':'application/x-www-form-urlencoded'})) as r:assert '/panel.html' in r.url
  post(admin,'/admin/api/config',dict(maxSessions=30,open=False,groups=[dict(id='general',name='General',names=['ana'])],timeoutSeconds=300,sessionMinutes=0),'PUT')
  ids={}
  for kind in ['java','python','web','development','test']:
   task=post(admin,'/admin/api/tasks',dict(name=kind,type=kind));ids[kind]=task['id']
   edit=dict(name=kind,statement='Oficial '+kind,allGroups=True,groupIds=[],glossary='',resources=dict(glossary=False,statementImages=False,initial=False,files=False,webImages=False,scratch=kind=='test'))
   if kind=='test':edit['quiz']=dict(shuffleQuestions=True,shuffleOptions=True,questions=[dict(id='q1',text='Única',multiple=False,options=[dict(id='a',text='Uno'),dict(id='b',text='Dos')],correct=['b']),dict(id='q2',text='Varias',multiple=True,options=[dict(id='a',text='A'),dict(id='b',text='B'),dict(id='c',text='C')],correct=['a','c']),dict(id='q3',text='Vacía',multiple=False,options=[dict(id='a',text='Sí'),dict(id='b',text='No')],correct=['a'])])
   post(admin,'/admin/api/tasks/'+task['id'],edit,'PUT')
  post(admin,'/admin/api/admissions-open',dict(open=True),'PUT');post(student,'/api/entry',dict(name='ana'))
  tasks=json.loads(request(student,'/api/student/tasks'));assert len(tasks)==5;assert all('correct' not in json.dumps(t) for t in tasks)
  assert tasks==json.loads(request(student,'/api/student/tasks'))
  draft=json.loads(request(student,'/api/student/draft'));draft['work'][ids['test']]['answers']={'q1':['b'],'q2':['a']};draft['work'][ids['test']]['scratch']='SCRATCH-NOT-DELIVER';draft['work'][ids['development']]['code']='  Texto\n\n    final'
  draft=post(student,'/api/student/draft',draft,'PUT')
  preview=post(student,'/api/student/submission-preview',dict(revision=draft['revision']))['text'];assert 'CORRECCIÓN DEL TEST' not in preview and 'SCRATCH-NOT-DELIVER' not in preview
  for i in range(2):post(student,'/api/student/submit',dict(revision=draft['revision']))
  summaries=json.loads(request(admin,'/admin/api/deliveries'));assert len(summaries)==1
  saved=json.loads(request(admin,'/admin/api/deliveries/'+summaries[0]['id']));assert saved['text'].count('CORRECCIÓN DEL TEST')==1;assert 'Nota: 3,33' in saved['text'];assert '  Texto\n\n    final' in saved['text']
  for file in (base/'config/deliveries').glob('*.json'):assert 'SCRATCH-NOT-DELIVER' not in file.read_text()
  try:post(student,'/api/student/analyze',dict(taskId=ids['python'],code='if True',files=[]));raise AssertionError('Análisis desactivado debería rechazarse')
  except urllib.error.HTTPError as e:assert e.code==400
  csv=request(admin,'/admin/api/csv/tasks').decode('utf-8');assert 'recursos_json' in csv and 'test_json' in csv
  post(student,'/api/student/leave',{})
  print('OK HTTP JAR final: entrada, cinco tipos, mezcla estable, borrador, Desarrollo, envío/corrección privada, reemplazo, CSV y análisis desactivado.')
 finally:
  server.terminate()
  try:server.wait(timeout=10)
  except subprocess.TimeoutExpired:server.kill();server.wait()
  log.close()
