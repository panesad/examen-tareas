#!/usr/bin/env python3
"""Comprueba Terminal local con el JAR y un agente simulado. Requiere Node.js con WebSocket."""
from pathlib import Path
import tempfile,subprocess,urllib.request,urllib.parse,urllib.error,http.cookiejar,http.client,json,time
ROOT=Path(__file__).resolve().parents[1]
ADMIN_PROPERTIES='passwordHash=$2a$10$Pdq.HW9q5MIoJ1DNAmsqJ.5vtEJoqz.Mw3vuKEaA03roE3UnX3I9C\n'
with tempfile.TemporaryDirectory(prefix='exam260-http-') as directory:
 base=Path(directory);(base/'config').mkdir();(base/'config/admin.properties').write_text(ADMIN_PROPERTIES)
 log=open(base/'server.log','w');server=subprocess.Popen(['java','-jar',str(ROOT/'target/examen-tareas-3.5.0.jar'),'--server.port=18083','--server.address=127.0.0.1','--local.preview.domain=vm.example.test','--local.preview.exam-origin=https://exam.example.test'],cwd=base,stdout=log,stderr=log)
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
  panel=request(admin,'/admin/panel.html').decode()
  creation_options=panel.split('<select id="new-task-type">',1)[1].split('</select>',1)[0]
  assert '<option value="local">Terminal local</option>' in creation_options
  assert 'local' in json.loads(request(admin,'/api/classroom'))['types']
  task=post(admin,'/admin/api/tasks',dict(name='Linux local',type='local'))
  endpoint='/admin/api/tasks/'+task['id']+'/local'
  assert json.loads(request(admin,endpoint))['workspace']=='examen-trabajo'
  archive_only=post(admin,endpoint,dict(editor=False,terminal=False,archive=True,workspace='~/proyecto-redes'),'PUT')
  assert archive_only['archive'] and not archive_only['editor']
  assert archive_only['workspace']=='proyecto-redes'
  assert post(admin,'/admin/api/tasks/'+task['id']+'/local',dict(editor=True,languages=['python'],terminal=True,script='echo test',archive=True,workspace='proyecto-redes'),'PUT')['editor']
  import base64, io, zipfile
  def zip_payload(name):
   binary=io.BytesIO()
   with zipfile.ZipFile(binary,'w') as archive: archive.writestr(name,'inicio')
   return base64.b64encode(binary.getvalue()).decode()
  options=dict(editor=True,languages=['python'],terminal=True,script='echo test',archive=True,workspace='proyecto-redes',previewPorts=[8080])
  try:
   post(admin,endpoint,{**options,'initialZip':zip_payload('../fuera.txt')},'PUT')
   raise AssertionError('El ZIP no debe permitir rutas fuera del proyecto')
  except urllib.error.HTTPError as error:
   assert error.code==400
  path_edit='/admin/api/tasks/'+task['id']
  merged=dict(name='Linux local actualizado',statement='Enunciado guardado con recursos',allGroups=True,groupIds=[],glossary='',
              localOptions={**options,'initialZip':zip_payload('datos/base.txt')})
  try:
   post(admin,path_edit,{**merged,'localOptions':{**options,'initialZip':zip_payload('../fuera.txt')}},'PUT')
   raise AssertionError('El guardado conjunto debe rechazar un ZIP inválido')
  except urllib.error.HTTPError as error:
   assert error.code==400
  assert next(item for item in json.loads(request(admin,'/admin/api/tasks')) if item['id']==task['id'])['name']==task['name']
  updated=post(admin,path_edit,merged,'PUT')
  assert updated['statement']==merged['statement']
  assert json.loads(request(admin,endpoint))['initialZip']==merged['localOptions']['initialZip']
  zip_task=post(admin,'/admin/api/tasks',dict(name='Linux ZIP sin editor',type='local'))
  zip_endpoint='/admin/api/tasks/'+zip_task['id']+'/local'
  post(admin,zip_endpoint,dict(editor=False,terminal=False,archive=True,workspace='proyecto-redes'),'PUT')
  post(admin,'/admin/api/admissions-open',dict(open=True),'PUT')
  post(student,'/api/entry',dict(name='ana'))
  draft=json.loads(request(student,'/api/student/draft'))
  updated=post(student,'/api/student/draft',draft,'PUT')
  assert updated['revision']==draft['revision']+1
  path='/api/student/tasks/'+task['id']+'/local'
  assert json.loads(request(student,path))['detected'] is False
  agent=subprocess.Popen(['node','-e',"""
let available=2; const ws=new WebSocket('ws://127.0.0.1:18083/api/examen-connect');
ws.onopen=()=>ws.send(JSON.stringify({op:'hello', room:'principal', name:' ANA ',customWorkspace:true,initialFiles:true,webPreview:true}));
ws.onerror=(event)=>{console.log(JSON.stringify({error:event.error?.message||String(event)}));process.exit(1);};
ws.onmessage=event=>{
 const data=JSON.parse(event.data);
 if(data.op==='open'){
  ws.send(JSON.stringify({op:'opened',generation:data.generation}));
  ws.send(JSON.stringify({op:'output',generation:data.generation,data:'\\u001b[32mSalida UTF-8: español\\u001b[0m\\r\\n'}));
 } else if(data.op==='prepare'){
  if (data.workspace!=='proyecto-redes' || !data.zip) throw Error('ZIP inicial inesperado');
  ws.send(JSON.stringify({op:'response',id:data.id,result:{prepared:true}}));
 } else if(data.op==='command'){
  ws.send(JSON.stringify({op:'response',id:data.id,result:{out:'Comprobación correcta',err:'',exit:0,truncated:false}}));
 } else if(data.op==='archive'){
  if(data.workspace!=='proyecto-redes') throw Error('Carpeta ZIP inesperada');
  if (available) {
   ws.send(JSON.stringify({op:'chunk',id:data.id,data:'UEsFBgAAAAAAAAAAAAAAAAAAAAAAAA=='}));
   ws.send(JSON.stringify({op:'response',id:data.id,result:{completed:true}}));
   available--;
  } else ws.send(JSON.stringify({op:'response',id:data.id,error:'Fallo de prueba'}));
 } else if(data.op==='http-preview'){
  if (data.port!=='8080' || (data.cookie||'').includes('ExamenPreview')) throw Error('Petición web no autorizada');
  if (data.method==='POST' && Buffer.from(data.body,'base64').toString()!=='log=ana')
   throw Error('Formulario no recibido');
  const external=data.path==='/salir', internal=data.path==='/entrar';
  ws.send(JSON.stringify({op:'response',id:data.id,result:{
   status:external||internal?302:200, body:Buffer.from('Servicio de la VM').toString('base64'),
   contentType:'text/html;charset=UTF-8', location:external?'https://example.org/':internal?data.origin+'/interno':'',
   cookies:['wp=si; Domain=.example.test; Path=/; HttpOnly']}}));
  return;
 } else if(data.op==='file'){
  if(data.workspace!=='proyecto-redes') throw Error('Carpeta de explorador inesperada');
  ws.send(JSON.stringify({op:'response',id:data.id,result:{entries:[]}}));
 }
 console.log(JSON.stringify(data));
};
"""],stdout=subprocess.PIPE,text=True)
  try:
   challenge=json.loads(agent.stdout.readline())
   assert challenge['op']=='challenge'
   assert json.loads(request(student,path))['detected']
   pairing=post(student,path+'/pair',dict(code=challenge['code']))
   assert pairing['linked'] and pairing['previewPorts']==[8080]
   with student.open(url+'/index.html') as page:
    assert 'https://*.vm.example.test' in page.headers['Content-Security-Policy']
   assert json.loads(agent.stdout.readline())['op']=='paired'
   assert json.loads(request(student,path))['previewPorts']==[8080]
   try:
    post(student,path+'/preview',dict(port=22,path='/'))
    raise AssertionError('Puerto sin autorización')
   except urllib.error.HTTPError as error:
    assert error.code==403
   open_url=urllib.parse.urlsplit(post(student,path+'/preview',dict(port=8080,path='/'))['url'])
   def preview_request(route, cookie='', method='GET', origin=None, body=None):
    connection=http.client.HTTPConnection('127.0.0.1',18083,timeout=10)
    headers={'Host':open_url.netloc,'Cookie':cookie}
    if origin: headers['Origin']=origin
    connection.request(method,route,body=body,headers=headers)
    response=connection.getresponse()
    result=response.status,dict(response.getheaders()),response.read()
    connection.close()
    return result
   bootstrap=open_url.path+'?'+open_url.query
   assert preview_request('/')[0]==403
   status,headers,_=preview_request(bootstrap)
   assert status==303 and headers['Location']=='/'
   cookie=headers['Set-Cookie'].split(';')[0]
   assert preview_request(bootstrap)[0]==403
   status,headers,body=preview_request('/',cookie)
   assert status==200 and body==b'Servicio de la VM'
   assert "connect-src 'self'" in headers['Content-Security-Policy']
   assert 'frame-ancestors https://exam.example.test' in headers['Content-Security-Policy']
   assert 'Domain=' not in headers['Set-Cookie']
   assert preview_request('/salir',cookie)[0]==403
   status,headers,_=preview_request('/entrar',cookie)
   assert status==302 and headers['Location']=='/interno'
   assert preview_request('/',cookie,'POST','https://exam.example.test','log=ana')[0]==403
   assert preview_request('/',cookie,'POST','https://'+open_url.netloc,'log=ana')[0]==200
   assert urllib.parse.urlsplit(post(student,path+'/preview',dict(port=8080,path='/interno'))['url']).netloc==open_url.netloc
   h,_=token(student)
   request(student,path+'/preview',method='DELETE',headers=h)
   assert preview_request('/',cookie)[0]==404
   assert post(student,path+'/prepare',{})['prepared']
   assert json.loads(agent.stdout.readline())['op']=='prepare'
   assert post(student,path+'/prepare',{})['prepared']
   assert post(student,path+'/file',dict(op='list',path=''))==dict(entries=[])
   assert json.loads(agent.stdout.readline())['operation']=='list'
   post(student,path+'/io',dict(op='open'))
   assert json.loads(agent.stdout.readline())['op']=='open'
   time.sleep(.15)
   result=post(student,path+'/io',dict(op='poll'))
   assert result['open'] and 'español' in result['data']
   draft=json.loads(request(student,'/api/student/draft'))
   post(student,'/api/student/submit',dict(revision=draft['revision'])); rows=json.loads(request(admin,'/admin/api/deliveries')); response=json.loads(request(admin,'/admin/api/deliveries/'+rows[0]['id']))
   assert 'Salida UTF-8: español' in response['text'] and '\\u001b' not in response['text']
   assert 'Comprobación correcta' in response['text']
   from zipfile import ZipFile
   with ZipFile(base/'config/deliveries'/f"{rows[0]['id']}.linux.zip") as evidence:
    assert 'terminal-local-'+zip_task['id']+'/archivos.zip' in evidence.namelist()
   try:
    post(student,'/api/student/submit',dict(revision=draft['revision']))
    raise AssertionError('La segunda entrega debía fallar')
   except urllib.error.HTTPError as error:
    assert error.code==409
   assert response==json.loads(request(admin,'/admin/api/deliveries/'+rows[0]['id']))
   print('Vinculación WebSocket, autorización, E/S, RPC y evidencia correctas')
  finally:
   agent.terminate()
   agent.wait(timeout=5)

 except Exception as exc:
  print((base/'server.log').read_text())
  if isinstance(exc,urllib.error.HTTPError): print(exc.code,exc.read())
  raise
 finally:
  server.terminate()
  try:server.wait(timeout=10)
  except subprocess.TimeoutExpired:server.kill();server.wait()
  log.close()
