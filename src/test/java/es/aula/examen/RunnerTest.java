package es.aula.examen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;
class RunnerTest {
 @TempDir Path temp;
 @Test void rejectsUnknownLanguage() {assertThrows(IllegalArgumentException.class,()->new Runner("false","java","python").execute("ruby","x",""));}
 @Test void capsOutputAndPassesIsolationFlags() throws Exception {
  Path flags=temp.resolve("flags"), fake=temp.resolve("podman");
  Files.writeString(fake,"#!/usr/bin/python3\nimport sys\nif sys.argv[1]=='run':\n open('"+flags+"','w').write(' '.join(sys.argv[1:]))\n print('x'*100000)\n");fake.toFile().setExecutable(true);
  var r=new Runner(fake.toString(),"java-image","python-image").execute("python","print(1)","");
  assertTrue(r.truncated());assertEquals(65536,r.output().getBytes(java.nio.charset.StandardCharsets.UTF_8).length);assertEquals(0,r.exitCode());
  String f=Files.readString(flags);for(String flag:new String[]{"--network=none","--read-only","--cap-drop=ALL","--memory=512m","--pids-limit=96","--userns=keep-id","--pull=never"})assertTrue(f.contains(flag));
 }
 @Test void stagesAllJavaFilesAndCleansTemporaryDirectory() throws Exception {
  Path marker=temp.resolve("submission-path"),fake=temp.resolve("java-podman");
  Files.writeString(fake,"#!/usr/bin/python3\nimport sys,pathlib\nif sys.argv[1]=='run':\n mount=sys.argv[sys.argv.index('--volume')+1].split(':')[0]\n p=pathlib.Path(mount)\n assert (p/'examen/Main.java').read_text().startswith('package examen;')\n assert (p/'examen/Persona.java').read_text().startswith('package examen;')\n assert (p/'stdin.txt').read_text()=='Ana\\n'\n pathlib.Path('"+marker+"').write_text(mount)\n print('OK')\n");fake.toFile().setExecutable(true);
  var files=java.util.List.of(new JavaProject.Source("Main.java","package examen; class Main {}"),new JavaProject.Source("Persona.java","package examen; class Persona {}"));
  var result=new Runner(fake.toString(),"java-image","python-image").executeJava(files,"Ana\n");
  assertEquals(0,result.exitCode());assertEquals("OK",result.output().trim());assertFalse(Files.exists(Path.of(Files.readString(marker))));
 }
}
