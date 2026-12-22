"""Only regular manifest-validated files, atomic replacement, no student paths on host."""
import io, os, pathlib, sys, tarfile
root=pathlib.Path('/work')
with tarfile.open(fileobj=io.BytesIO(sys.stdin.buffer.read(3*1024*1024)), mode='r:') as archive:
    for member in archive:
        relative=pathlib.PurePosixPath(member.name)
        if not member.isfile() or relative.is_absolute() or '..' in relative.parts or not member.name.startswith('src/main/') or member.size>65536:
            raise ValueError('Invalid file')
        target=root.joinpath(*relative.parts)
        if any(p.is_symlink() for p in [target,*target.parents]): raise ValueError('Symlink')
        data=archive.extractfile(member).read(65537)
        temporary=target.with_name('.save-'+target.name)
        fd=os.open(temporary,os.O_WRONLY|os.O_CREAT|os.O_TRUNC|os.O_NOFOLLOW,0o644)
        with os.fdopen(fd,'wb') as out: out.write(data)
        os.replace(temporary,target)
