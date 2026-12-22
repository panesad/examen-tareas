from pathlib import Path
from urllib.request import Request,build_opener,HTTPCookieProcessor
from urllib.error import HTTPError,URLError
from urllib.parse import urlencode
from http.cookiejar import CookieJar
from concurrent.futures import ThreadPoolExecutor
import os,json,tempfile,subprocess,time,shutil,zipfile,io
root=Path(__file__).resolve().parents[1]
class Client:
 def __init__(self):self.op=build_opener(HTTPCookieProcessor(CookieJar()));self.csrf={}
 def call(self,path,method='GET',data=None,expected=200,form=False):
  headers={};body=None
  if data is not None:body=urlencode(data).encode() if form else json.dumps(data).encode();headers['Content-Type']='application/x-www-form-urlencoded' if form else 'application/json'
  prefix='/'.join(path.split('/')[:3]) if path.startswith('/aula/') else ''
  if method!='GET' and not form:
   token=self.csrf.get(prefix)
   if token:headers[token['headerName']]=token['token']
  try:
   with self.op.open(Request('http://127.0.0.1:18095'+path,data=body,headers=headers,method=method),timeout=90) as r:status,b=r.status,r.read()
  except HTTPError as e:status,b=e.code,e.read()
  assert status==expected,(path,status,b[:1000]);return b
 def j(self,path,method='GET',data=None,expected=200):return json.loads(self.call(path,method,data,expected))
 def upload(self,path,fields,archive,expected=200):
  boundary='AulaTestBoundaryABC123';parts=[]
  for key,value in fields.items():
   for item in value if isinstance(value,list) else [value]:parts.append(('--'+boundary+'\r\nContent-Disposition: form-data; name="'+key+'"\r\n\r\n'+str(item)+'\r\n').encode())
  parts.append(('--'+boundary+'\r\nContent-Disposition: form-data; name="file"; filename="aula.zip"\r\nContent-Type: application/zip\r\n\r\n').encode()+archive+b'\r\n');parts.append(('--'+boundary+'--\r\n').encode())
  token=self.csrf[''];headers={'Content-Type':'multipart/form-data; boundary='+boundary,token['headerName']:token['token']}
  try:
   with self.op.open(Request('http://127.0.0.1:18095'+path,data=b''.join(parts),headers=headers,method='POST'),timeout=90) as response:status,body=response.status,response.read()
  except HTTPError as error:status,body=error.code,error.read()
  assert status==expected,(path,status,body[:1000]);return json.loads(body)
 def token(self,base=''):self.csrf[base]=self.j(base+'/api/csrf');return self.csrf[base]
 def admin(self,base,password):
  t=self.token(base);self.call(base+'/admin/login','POST',{'username':'admin','password':password,t['parameterName']:t['token']},form=True);self.token(base)
with tempfile.TemporaryDirectory(prefix='aulas-http-') as d:
 pth=Path(d);(pth/'config').mkdir();(pth/'config/admin.properties').write_text('passwordHash=$2a$10$427BMod1BmZQpjlDdoEkLOz3G/OBDQyksCVCgowUAIU7zbleZjyM.\n');(pth/'config/tasks').mkdir();(pth/'config/tasks/tasks.json').write_text(json.dumps([{'id':'a'*32,'name':'Tarea anterior','type':'python','statement':'Enunciado conservado','allGroups':True,'groupIds':[],'glossary':'','initial':None,'resources':{'glossary':False,'statementImages':False,'initial':False,'files':False,'webImages':False,'scratch':False,'database':False,'diagram':False,'tables':False}}]));(pth/'config/execution.json').write_text(json.dumps({'mode':'batch','turns':3,'runSeconds':20,'inputSeconds':180,'interactiveLimit':5}));log=(pth/'multi-http.log').open('w')
 process=subprocess.Popen(['java','-Xmx512m','-jar',str(root/'dist/examen-tareas-3.5.0.jar'),'--server.port=18095','--server.address=127.0.0.1','--server.forward-headers-strategy=framework'],cwd=pth,env={k:v for k,v in os.environ.items() if k in ("PATH","HOME","JAVA_HOME","LANG","TMPDIR")},stdout=log,stderr=subprocess.STDOUT)
 try:
  owner=Client()
  for _ in range(120):
   try:owner.token();break
   except URLError:time.sleep(.1)
  owner.j('/aulas/api/state',expected=401);owner.j('/aulas/api/login','POST',{'password':'test-only-password'});owner.token();print('Owner OK',owner.j('/aulas/api/state'));assert owner.j('/aulas/api/state')['limits']['turns']==3
  owner.admin('/aula/principal','test-only-password');owner.token();assert owner.j('/aula/principal/admin/api/tasks')[0]['name']=='Tarea anterior';assert owner.j('/admin/api/tasks')[0]['statement']=='Enunciado conservado'
  for slug in ['java','python']:
   owner.j('/aulas/api/rooms','POST',{'slug':slug,'name':'Aula '+slug,'password':'classroom-password','types':['python','development'],'enabled':True})
  for slug in ['principal','java','python']:
   for suffix in ['', '/']:
    request=Request('http://127.0.0.1:18095/aula/'+slug+suffix,headers={'X-Forwarded-Proto':'https','X-Forwarded-Host':'examen.appanes.es'})
    # Stop redirects to inspect the HTTPS Location without making an external request.
    from urllib.request import HTTPRedirectHandler
    class NoRedirect(HTTPRedirectHandler):
     def redirect_request(self,*args,**kwargs):return None
    try:build_opener(NoRedirect).open(request,timeout=30);raise AssertionError('Expected redirect')
    except HTTPError as error:
     assert error.code==302
     target=error.headers['Location'];assert '/aula/'+slug+'/' in target,target
  teacher=Client();base='/aula/java';teacher.admin(base,'classroom-password');print('Teacher login OK',teacher.j(base+'/admin/api/state'))
  teacher.j('/aulas/api/state',expected=401)
  print('metadata',teacher.j(base+'/api/classroom'))
  other='/aula/python';teacher.j(other+'/admin/api/state',expected=401)
  tasks={}
  for slug in ['java','python']:
   base='/aula/'+slug;teacher.admin(base,'classroom-password');teacher.j(base+'/admin/api/config','PUT',{'maxSessions':30,'open':False,'groups':[{'id':'g','name':'G','names':['ana','luis']}],'timeoutSeconds':300,'sessionMinutes':0});t=teacher.j(base+'/admin/api/tasks','POST',{'name':'Tarea '+slug,'type':'python'});tasks[slug]=t['id'];resources=t['resources'];resources['initial']=True;resources['multipleFiles']=True;resources['statementMarkdown']=True;resources['glossaryMarkdown']=True;teacher.j(base+'/admin/api/tasks/'+t['id'],'PUT',{'name':t['name'],'statement':'# Enunciado de módulos','allGroups':True,'groupIds':[],'glossary':'','resources':resources,'initial':{'code':'from ayuda import valor\nprint(valor)\n','html':'','css':'','js':'','files':[{'name':'ayuda.py','code':'valor = 7\n'}]}});teacher.j(base+'/admin/api/tasks','POST',{'name':'Prohibida','type':'java'},expected=403);teacher.j(base+'/admin/api/admissions-open','PUT',{'open':True})
  student=Client()
  for slug in ['java','python']:
   base='/aula/'+slug;student.token(base);entry=student.j(base+'/api/entry','POST',{'name':'ana'});student.token(base);print('Entry',entry);assert entry['redirect']==base+'/';listing=student.j(base+'/api/student/tasks');assert len(listing)==1 and listing[0]['id']==tasks[slug];draft=student.j(base+'/api/student/draft');assert [f['name'] for f in draft['work'][tasks[slug]]['files']]==['main.py','ayuda.py'];assert len(listing[0]['initialWork']['files'])==2;assert listing[0]['resources']['statementMarkdown'] is True;bad=json.loads(json.dumps(draft));bad['work'][tasks[slug]]['files']=bad['work'][tasks[slug]]['files'][:1];student.j(base+'/api/student/draft','PUT',bad,expected=400);student.j(base+'/api/student/executions','POST',{'taskId':tasks[slug],'code':'print(1)','stdin':'','mode':'batch','files':[{'name':'main.py','code':'print(1)'}]},expected=400);draft['work'][tasks[slug]]['code']='RESPUESTA_'+slug;draft=student.j(base+'/api/student/draft','PUT',draft);student.j(base+'/api/student/submit','POST',{'revision':draft['revision']})
  student.j('/aula/python/api/student/tasks/'+tasks['java']+'/java-files',expected=403)
  for slug in ['java','python']:
   base='/aula/'+slug;listing=teacher.j(base+'/admin/api/deliveries');assert len(listing)==1;body=teacher.call(base+'/admin/api/deliveries/'+listing[0]['id']+'/download').decode();assert 'RESPUESTA_'+slug in body;assert 'RESPUESTA_'+('python' if slug=='java' else 'java') not in body
  print('ISOLATION OK')
  with ThreadPoolExecutor(max_workers=30) as pool:
   replies=list(pool.map(lambda _:Client().j('/aula/java/api/classroom'),range(30)))
  assert all(v['id']=='java' for v in replies)
  Client().call('/aula/inexistente/api/classroom',expected=404)
  teacher.j('/aula/java/admin/api/appearance','PUT',{'theme':'dark'});teacher.j('/aula/java/admin/api/analysis','PUT',{'enabled':True});assert teacher.j('/aula/python/admin/api/appearance')['theme']=='light';assert teacher.j('/aula/python/admin/api/analysis')['java'] is False
  teacher.j('/aula/java/admin/api/appearance','PUT',{'theme':'both'});assert student.j('/aula/java/api/appearance')['theme']=='both'
  teacher.j('/aula/java/admin/api/appearance','PUT',{'theme':'other'},expected=400);assert student.j('/aula/java/api/appearance')['theme']=='both'
  assert teacher.j('/aula/python/admin/api/appearance')['theme']=='light'
  teacher.j('/aula/java/admin/api/execution','PUT',{'mode':'batch','turns':16,'runSeconds':25,'inputSeconds':120,'interactiveLimit':30});teacher.j('/aula/python/admin/api/execution','PUT',{'mode':'interactive','turns':16,'runSeconds':35,'inputSeconds':180,'interactiveLimit':30});assert teacher.j('/aula/java/admin/api/execution')['mode']=='batch';assert teacher.j('/aula/python/admin/api/execution')['mode']=='interactive'
  limits=owner.j('/aulas/api/state')['limits'];limits.update(turns=2,interactive=2,sessions=2);owner.j('/aulas/api/limits','PUT',limits);assert teacher.j('/aula/java/admin/api/execution')['turns']==2;assert teacher.j('/aula/python/admin/api/execution')['turns']==2
  third=Client();third.token('/aula/java');third.j('/aula/java/api/entry','POST',{'name':'luis'},expected=400);limits['sessions']=99;owner.j('/aulas/api/limits','PUT',limits)
  teacher.csrf['/aula/python']=teacher.csrf['/aula/java'];teacher.j('/aula/python/admin/api/appearance','PUT',{'theme':'dark'},expected=403);teacher.token('/aula/python')
  owner.j('/aulas/api/rooms/python','PUT',{'name':'Renombrada','password':'new-room-password','enabled':True,'types':['python','development']},expected=400)
  for slug in ['java','python']:
   base='/aula/'+slug;teacher.j(base+'/admin/api/admissions-open','PUT',{'open':False});student.j(base+'/api/student/leave','POST')
  teacher.j('/aula/java/admin/api/exam-exit-policy','PUT',{'lockOnExit':False});assert teacher.j('/aula/java/admin/api/state')['lockOnExit'] is False;assert teacher.j('/aula/python/admin/api/state')['lockOnExit'] is True
  delivery=teacher.j('/aula/java/admin/api/deliveries')[0]
  teacher.j('/aula/java/admin/api/deliveries/'+delivery['id']+'/unlock','POST')
  teacher.j('/aula/java/admin/api/admissions-open','PUT',{'open':True});student.j('/aula/java/api/entry','POST',{'name':'ana'});student.token('/aula/java')
  assert student.j('/aula/java/api/student/draft')['work'][tasks['java']]['code']=='RESPUESTA_java'
  teacher.j('/aula/java/admin/api/exam-exit-policy','PUT',{'lockOnExit':True},expected=400)
  teacher.j('/aula/java/admin/api/deliveries/'+delivery['id']+'/lock','POST');assert teacher.j('/aula/java/admin/api/state')['sessions']==[];student.j('/aula/java/api/entry','POST',{'name':'ana'},expected=400)
  teacher.j('/aula/java/admin/api/deliveries/'+delivery['id']+'/unlock','POST');student.j('/aula/java/api/entry','POST',{'name':'ana'});student.token('/aula/java');student.j('/aula/java/api/student/leave','POST');assert teacher.j('/aula/java/admin/api/deliveries')[0]['unlocked'] is True
  teacher.j('/aula/java/admin/api/admissions-open','PUT',{'open':False})
  owner.j('/aulas/api/rooms/python','PUT',{'name':'Renombrada','password':'new-room-password','enabled':True,'types':['python','development']})
  teacher.j('/aula/python/admin/api/state',expected=401);teacher.admin('/aula/python','new-room-password');assert teacher.j('/aula/python/admin/api/tasks')[0]['id']==tasks['python'];assert teacher.j('/aula/java/admin/api/state')['sessions']==[]
  archive=owner.call('/aulas/api/rooms/python/backup')
  with zipfile.ZipFile(io.BytesIO(archive)) as z:
   assert all(not n.endswith(('admin.properties','task-sql.properties','mail.properties')) for n in z.namelist());txt=[z.read(n).decode() for n in z.namelist() if n.endswith('.txt')];assert any('RESPUESTA_python' in t for t in txt);assert not any('RESPUESTA_java' in t for t in txt)
  edit={'slug':'copy','name':'Aula duplicada','password':'copied-password','enabled':True,'types':['python','development']}
  owner.j('/aulas/api/rooms/python/duplicate','POST',edit)
  copied=Client();copied.admin('/aula/copy','copied-password');assert copied.j('/aula/copy/admin/api/tasks')[0]['id']==tasks['python'];assert copied.j('/aula/copy/admin/api/tasks')[0]['resources']['statementMarkdown'] is True;assert copied.j('/aula/copy/admin/api/deliveries')==[];assert copied.j('/aula/copy/admin/api/state')['config']['open'] is False
  owner.j('/aulas/api/rooms/copy','DELETE')
  fields={'slug':'imported','name':'Aula importada','password':'imported-password','types':['python','development'],'deliveries':'true'}
  bad=io.BytesIO()
  with zipfile.ZipFile(bad,'w') as z:z.writestr('aula-original/../escape','bad')
  owner.upload('/aulas/api/import',fields,bad.getvalue(),expected=400);assert all(r['slug']!='imported' for r in owner.j('/aulas/api/state')['rooms'])
  owner.upload('/aulas/api/import',fields,archive)
  imported=Client();imported.admin('/aula/imported','imported-password');assert imported.j('/aula/imported/admin/api/tasks')[0]['id']==tasks['python'];restored=imported.j('/aula/imported/admin/api/deliveries');assert len(restored)==1 and restored[0]['locked'] and not restored[0]['unlocked'];assert imported.j('/aula/imported/admin/api/state')['sessions']==[]
  result=imported.call('/aula/imported/admin/api/deliveries/zip','POST',{'ids':[restored[0]['id']]})
  with zipfile.ZipFile(io.BytesIO(result)) as z:assert len(z.namelist())==1
  imported.j('/aula/imported/admin/api/deliveries','DELETE',{'ids':[restored[0]['id']]});assert imported.j('/aula/imported/admin/api/deliveries')==[];assert len(teacher.j('/aula/python/admin/api/deliveries'))==1
  imported.j('/aula/imported/admin/api/tasks','POST',{'name':'Solo en destino','type':'development'})
  owner.upload('/aulas/api/rooms/imported/import',{'deliveries':'true'},bad.getvalue(),expected=400);assert len(imported.j('/aula/imported/admin/api/tasks'))==2
  imported.j('/aula/imported/admin/api/admissions-open','PUT',{'open':True});owner.upload('/aulas/api/rooms/imported/import',{'deliveries':'true'},archive,expected=400);imported.j('/aula/imported/admin/api/admissions-open','PUT',{'open':False})
  replaced=owner.upload('/aulas/api/rooms/imported/import',{'deliveries':'true'},archive);assert replaced['restartRequired'] is False
  imported.j('/aula/imported/admin/api/tasks',expected=401);imported.admin('/aula/imported','imported-password');assert len(imported.j('/aula/imported/admin/api/tasks'))==1;assert len(imported.j('/aula/imported/admin/api/deliveries'))==1;assert imported.j('/aula/imported/api/classroom')['name']=='Aula importada'
  owner.upload('/aulas/api/rooms/imported/import',{'deliveries':'false'},archive);imported.admin('/aula/imported','imported-password');assert imported.j('/aula/imported/admin/api/deliveries')==[]
  owner.j('/aulas/api/rooms/imported','DELETE')
  owner.j('/aulas/api/rooms/python','PUT',{'name':'Renombrada','password':'','enabled':False,'types':['python','development']});teacher.call('/aula/python/entry.html',expected=404);owner.j('/aulas/api/rooms/python','PUT',{'name':'Renombrada','password':'','enabled':True,'types':['python','development']})
  teacher.admin('/aula/python','new-room-password');assert teacher.j('/aula/python/api/classroom')['name']=='Renombrada'
  # Authentication changes must not spill to another classroom or to the general administrator.
  owner.j('/aulas/api/rooms/principal','PUT',{'name':'Aula inicial','password':'new-initial-password','enabled':True,'types':['java','python','sql','web','development','test','linux','network','spring']});owner.j('/admin/api/tasks',expected=401);owner.admin('/aula/principal','new-initial-password');owner.token();assert owner.j('/admin/api/tasks')[0]['name']=='Tarea anterior'
  second_owner=Client();second_owner.token();second_owner.j('/aulas/api/login','POST',{'password':'test-only-password'});owner.j('/aulas/api/password','PUT',{'password':'new-general-password'});second_owner.j('/aulas/api/state',expected=401);owner.j('/aulas/api/state',expected=401);owner.j('/aulas/api/login','POST',{'password':'new-general-password'});owner.token()
  owner.j('/aulas/api/rooms/python','DELETE');owner.call('/aula/python/entry.html',expected=404);assert len(owner.j('/aulas/api/state')['rooms'])==2
  replaced=owner.upload('/aulas/api/rooms/principal/import',{'deliveries':'true'},archive);assert replaced['restartRequired'] is True
  owner.call('/aula/principal/entry.html',expected=503);owner.call('/admin/api/tasks',expected=503);assert owner.j('/aulas/api/state')['rooms'][0]['restartRequired'] is True
  # Restart the same installation and ensure migration did not move or overwrite legacy data.
  process.terminate();process.wait(timeout=60)
  process=subprocess.Popen(['java','-Xmx512m','-jar',str(root/'dist/examen-tareas-3.5.0.jar'),'--server.port=18095','--server.address=127.0.0.1','--server.forward-headers-strategy=framework'],cwd=pth,env={k:v for k,v in os.environ.items() if k in ("PATH","HOME","JAVA_HOME","LANG","TMPDIR")},stdout=log,stderr=subprocess.STDOUT)
  owner=Client()
  for _ in range(120):
   try:owner.token();break
   except URLError:time.sleep(.1)
  owner.j('/aulas/api/login','POST',{'password':'new-general-password'});owner.token();assert len(owner.j('/aulas/api/state')['rooms'])==2;teacher=Client();teacher.admin('/aula/java','classroom-password');assert teacher.j('/aula/java/admin/api/appearance')['theme']=='both';assert teacher.j('/aula/java/admin/api/state')['lockOnExit'] is False;assert teacher.j('/aula/java/admin/api/tasks')[0]['id']==tasks['java'];assert len(teacher.j('/aula/java/admin/api/deliveries'))==1;owner.admin('/aula/principal','new-initial-password');assert owner.j('/admin/api/tasks')[0]['id']==tasks['python']
  print('OK: aulas, permisos y cookies aislados, mismo alumno, datos y ajustes independientes, CSRF, límites globales, copia sin secretos, contraseñas, borrado y conservación tras reinicio.')
 except Exception:
  print((pth/'multi-http.log').read_text()[-7000:]);raise
 finally:process.terminate();process.wait(timeout=60);log.close()
