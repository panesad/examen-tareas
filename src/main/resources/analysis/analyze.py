import json,pathlib,warnings
errors=[]
for path in sorted(pathlib.Path('/submission').glob('*.py')):
    if path.name.startswith('.'):continue
    code=path.read_text(encoding='utf-8')
    def offset(line,col):
        if not line or not col:return -1
        lines=code.splitlines(keepends=True)
        prefix=''.join(lines[:max(0,line-1)])+(lines[line-1][:max(0,col-1)] if line<=len(lines) else '')
        return len(prefix.encode('utf-16-le'))//2
    with warnings.catch_warnings():
        warnings.simplefilter('ignore')
        try:compile(code,path.name,'exec',dont_inherit=True)
        except SyntaxError as e:
            start=offset(e.lineno,e.offset);end=offset(e.end_lineno,e.end_offset)
            errors.append(dict(file=path.name,line=e.lineno or 1,column=e.offset or 1,**{'from':start,'to':end},message=e.msg))
print(json.dumps(dict(diagnostics=errors),ensure_ascii=True))
