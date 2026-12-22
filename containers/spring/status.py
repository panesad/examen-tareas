import http.client, json, pathlib, sys
root=pathlib.Path('/work');phase=(root/'state').read_text() if (root/'state').exists() else 'compiling'
if phase=='starting':
    conn=http.client.HTTPConnection('127.0.0.1',8080,timeout=1)
    try:
        conn.request('HEAD',sys.argv[1]+'/');conn.getresponse();phase='running'
    except OSError: pass
    finally: conn.close()
log=''
if (root/'console.log').exists():
    with (root/'console.log').open('rb') as stream:
        stream.seek(0,2);stream.seek(max(0,stream.tell()-24000));log=stream.read().decode('utf-8','replace')
print(json.dumps({'phase':phase,'log':log}))
