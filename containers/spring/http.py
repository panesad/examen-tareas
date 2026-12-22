"""Bounded HTTP bridge, fixed loopback destination; never forwards exam cookies."""
import base64, http.client, json, sys
request=json.loads(sys.stdin.buffer.read(400000))
headers={'Accept-Encoding':'identity','Connection':'close'}
if request.get('contentType'): headers['Content-Type']=request['contentType']
if request.get('cookie'): headers['Cookie']=request['cookie']
conn=http.client.HTTPConnection('127.0.0.1',8080,timeout=5)
try:
    conn.request(request['method'],request['path'],base64.b64decode(request['body']),headers)
    response=conn.getresponse();body=response.read(2*1024*1024+1)
    if len(body)>2*1024*1024: raise ValueError('Response too large')
    grouped={}
    for key,value in response.getheaders():
        if key.lower() in ('content-type','location','set-cookie'): grouped.setdefault(key.lower(),[]).append(value)
    print(json.dumps({'status':response.status,'headers':grouped,'body':base64.b64encode(body).decode()}))
finally: conn.close()
