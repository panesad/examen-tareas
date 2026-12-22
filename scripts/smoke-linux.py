#!/usr/bin/env python3
"""HTTP integration of the final JAR. Uses a fake runtime, never a student shell.
Set RUN_LINUX_BROWSER=1 and NODE_PATH with playwright-core to also test Chromium UI.
"""
from pathlib import Path
import tempfile,subprocess,urllib.request,urllib.parse,urllib.error,http.cookiejar,json,time,os,io,zipfile
ROOT=Path(__file__).resolve().parents[1]
FAKE=r'''#!/usr/bin/env python3
import sys,os,pathlib,json,tarfile,io
base=pathlib.Path(os.environ['EXAM_LINUX_TEST_ROOT']);args=sys.argv[1:]
with (base/'calls.jsonl').open('a') as log: log.write(json.dumps(args)+'\n')
if args[0]=='info':print('true')
elif args[0]=='ps':pass
elif args[0]=='run':
 name=args[args.index('--name')+1];(base/name).mkdir(exist_ok=True);print(name)
elif args[0]=='rm':pass
elif args[0]=='exec':
 name=next(a for a in args if a.startswith('exam-linux-'));work=base/name
 if 'tar' in args:
  with tarfile.open(fileobj=io.BytesIO(sys.stdin.buffer.read())) as tar:
   for entry in tar:
    assert not entry.name.startswith('/') and '..' not in entry.name.split('/')
    target=work/entry.name
    if entry.isdir():target.mkdir(parents=True,exist_ok=True)
    elif entry.isfile():target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(tar.extractfile(entry).read());target.chmod(entry.mode)
 elif '/opt/archive.py' in args:
  output=io.BytesIO()
  with tarfile.open(fileobj=output,mode='w') as tar:
   for p in sorted(work.rglob('*')):tar.add(p,arcname=str(p.relative_to(work)),recursive=False)
  sys.stdout.buffer.write(output.getvalue())
 elif '/opt/terminal.py' in args:
  print('alumno@linux:~$ ',end='',flush=True);line=''
  for raw in sys.stdin:
   m=json.loads(raw)
   if 'data' in m:
    import base64
    data=base64.b64decode(m['data']).decode();line+=data
    if '\r' in line or '\n' in line:
     if 'EJERCICIO' in line:(work/'resultado.txt').write_text('Trabajo del alumno')
     print('\r\nPrueba simulada OK\r\nalumno@linux:~$ ',end='',flush=True);line=''
'''
with tempfile.TemporaryDirectory(prefix='exam270-http-') as directory:
 base=Path(directory);(base/'config').mkdir();(base/'runtime').mkdir()
 (base/'config/admin.properties').write_text('passwordHash=$2a$10$Pdq.HW9q5MIoJ1DNAmsqJ.5vtEJoqz.Mw3vuKEaA03roE3UnX3I9C\n')
 fake=base/'fake-podman';fake.write_text(FAKE);fake.chmod(0o700)
 env={**os.environ,'EXAM_LINUX_TEST_ROOT':str(base/'runtime')}
 with (base/'server.log').open('w') as log:
  server=subprocess.Popen(['java','-jar',str(ROOT/'dist/examen-tareas-2.7.1.jar'),'--server.port=18083','--server.address=127.0.0.1','--linux.podman='+str(fake)],cwd=base,stdout=log,stderr=log,env=env)
  url='http://127.0.0.1:18083'
  def client():return urllib.request.build_opener(urllib.request.ProxyHandler({}),urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
  admin,student=client(),client()
  def request(c,path,data=None,method='GET',headers=None):
   if data is not None and not isinstance(data,bytes):data=json.dumps(data).encode()
   with c.open(urllib.request.Request(url+path,data=data,method=method,headers={'Content-Type':'application/json',**(headers or {})}),timeout=25) as r:return r.read()
  def token(c):
   d=json.loads(request(c,'/api/csrf'));return {d['headerName']:d['token']},d
  def post(c,path,data,method='POST'):return json.loads(request(c,path,data,method,token(c)[0]))
  try:
   for i in range(100):
    try:request(admin,'/entry.html');break
    except urllib.error.URLError:
     if server.poll() is not None:raise AssertionError((base/'server.log').read_text())
     time.sleep(.15)
   headers,t=token(admin);form=urllib.parse.urlencode({'username':'admin','password':'test-only-password',t['parameterName']:t['token']}).encode()
   request(admin,'/admin/login',form,'POST',{'Content-Type':'application/x-www-form-urlencoded'})
   post(admin,'/admin/api/config',dict(maxSessions=30,open=False,groups=[dict(id='g',name='General',names=['ana','browser'])],timeoutSeconds=300,sessionMinutes=0),'PUT')
   task=post(admin,'/admin/api/tasks',dict(name='01 Linux',type='linux'));tid=task['id']
   data=io.BytesIO()
   with zipfile.ZipFile(data,'w') as z:z.writestr('datos/entrada.txt','Inicial del profesor')
   boundary='----LinuxTest';body=(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="initial.zip"\r\nContent-Type: application/zip\r\n\r\n').encode()+data.getvalue()+f'\r\n--{boundary}--\r\n'.encode()
   request(admin,f'/admin/api/tasks/{tid}/linux-initial',body,'POST',{**token(admin)[0],'Content-Type':'multipart/form-data; boundary='+boundary})
   assert json.loads(request(admin,f'/admin/api/tasks/{tid}/linux-initial'))[0]['entries']==['datos/entrada.txt']
   post(admin,'/admin/api/admissions-open',dict(open=True),'PUT');post(student,'/api/entry',dict(name='ana'))
   prefix=f'/api/student/tasks/{tid}/linux'
   first=post(student,prefix+'/start',{});again=post(student,prefix+'/start',{});assert first['terminal']==again['terminal']
   import base64
   payload=dict(terminal=first['terminal'],sequence=1,data=base64.b64encode(b'EJERCICIO\r').decode())
   assert post(student,prefix+'/input',payload)==post(student,prefix+'/input',payload)
   time.sleep(.15);draft=json.loads(request(student,'/api/student/draft'));post(student,'/api/student/submit',dict(revision=draft['revision']))
   row=json.loads(request(admin,'/admin/api/deliveries'))[0];assert row['linux'];archive=request(admin,f'/admin/api/deliveries/{row["id"]}/linux')
   with zipfile.ZipFile(io.BytesIO(archive)) as z:
    assert z.read(tid+'/resultado.txt')==b'Trabajo del alumno';assert z.read(tid+'/datos/entrada.txt')==b'Inicial del profesor';assert b'01 Linux' in z.read('LEEME.txt')
   saved=json.loads(request(admin,f'/admin/api/deliveries/{row["id"]}'));assert 'SHA-256' in saved['text']
   post(student,prefix+'/reset?restore=false',{});post(student,prefix+'/reset?restore=true',{})
   # Browser test is optional. Runtime stays a stub; it does not execute shell code.
   if os.environ.get('RUN_LINUX_BROWSER')=='1':subprocess.run(['node',str(ROOT/'scripts/test-linux-browser.cjs')],input=json.dumps(dict(url=url,task=tid)).encode(),check=True,env=os.environ)
   post(student,'/api/student/leave',{})
   try:request(student,prefix+'/terminal');raise AssertionError('Revoked session admitted')
   except urllib.error.HTTPError as e:assert e.code==401
   post(admin,f'/admin/api/deliveries/{row["id"]}/unlock',{});post(student,'/api/entry',dict(name='ana'));post(student,prefix+'/start',{})
   print('OK Linux HTTP: ZIP inicial, entrada, terminal persistente, deduplicación, entrega ZIP+hash, reset, recuperación, revocación y desbloqueo.')
  finally:
   server.terminate()
   try:server.wait(timeout=10)
   except subprocess.TimeoutExpired:server.kill();server.wait()
