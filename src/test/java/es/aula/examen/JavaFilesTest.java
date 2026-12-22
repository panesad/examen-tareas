package es.aula.examen;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import org.apache.commons.compress.archivers.tar.*;
class JavaFilesTest {
 @TempDir Path temp;
 @Test void inputPersistsAndRejectsBinaryNamesDuplicatesAndQuota()throws Exception{
  var initial=new InputFiles(temp.resolve("input"));assertEquals("datos-aula.csv",initial.upload("Datos Áula.csv","a,b\n1,2".getBytes()));assertEquals(1,new InputFiles(temp.resolve("input")).list().size());
  assertThrows(IllegalArgumentException.class,()->initial.upload("datos-aula.csv",new byte[0]));assertThrows(IllegalArgumentException.class,()->initial.upload("../evil.txt",new byte[0]));assertThrows(IllegalArgumentException.class,()->initial.upload("bin.txt",new byte[]{0}));assertThrows(IllegalArgumentException.class,()->initial.upload("bad.txt",new byte[]{(byte)0xff}));assertThrows(IllegalArgumentException.class,()->initial.upload("large.txt",new byte[256*1024+1]));
  for(int i=0;i<3;i++)initial.upload("part"+i+".txt","a".repeat(256*1024).getBytes());assertThrows(IllegalArgumentException.class,()->initial.upload("more.txt","a".repeat(256*1024).getBytes()));assertTrue(initial.delete("datos-aula.csv"));assertEquals(3,new InputFiles(temp.resolve("input")).list().size());
 }
 @Test void snapshotsAndSessionLifecycle()throws Exception{
  var clock=new AdmissionsTest.Time();var admissions=new Admissions(temp.resolve("admissions.json"),new com.fasterxml.jackson.databind.ObjectMapper(),clock);admissions.update(TestGroups.config(30,true,List.of(),List.of("alumno-"),60));var initial=new InputFiles(temp.resolve("input"));initial.upload("inicio.txt","inicial".getBytes());var workspaces=new JavaWorkspaces(admissions,initial);
  var first=admissions.admit("alumno-a");var w=workspaces.prepare(first.id());workspaces.commit(first.id(),w,Map.of("datos.txt","propio".getBytes()));initial.delete("inicio.txt");initial.upload("otro.txt","nuevo".getBytes());var second=admissions.admit("alumno-b");
  assertEquals("inicial",workspaces.content(first.id(),"entrada","inicio.txt").text());assertEquals("otro.txt",workspaces.list(second.id(),"entrada").get(0).path());assertTrue(workspaces.list(second.id(),"salida").isEmpty());
  admissions.revoke(first.id());workspaces.commit(first.id(),w,Map.of("tarde.txt",new byte[0]));assertThrows(JavaWorkspaces.Gone.class,()->workspaces.prepare(first.id()));var again=admissions.admit("alumno-a");assertTrue(workspaces.list(again.id(),"salida").isEmpty());
  clock.now=clock.now.plusSeconds(61);admissions.cleanup();assertThrows(JavaWorkspaces.Gone.class,()->workspaces.prepare(second.id()));
 }
 static byte[] tar(String name,byte[] content,byte type)throws Exception{var bytes=new ByteArrayOutputStream();try(var out=new TarArchiveOutputStream(bytes)){var entry=new TarArchiveEntry(name,type,true);if(type==TarConstants.LF_NORMAL)entry.setSize(content.length);else entry.setLinkName("/etc/passwd");out.putArchiveEntry(entry);if(type==TarConstants.LF_NORMAL)out.write(content);out.closeArchiveEntry();}return bytes.toByteArray();}
 @Test void outputArchiveRejectsTraversalLinksSpecialFilesAndOversize()throws Exception{
  assertEquals("hola",TextFiles.content("sub/result.txt",TextFiles.unpack(tar("./sub/result.txt","hola".getBytes(),TarConstants.LF_NORMAL))).text());
  for(String name:List.of("../outside.txt","/absolute.txt","sub/../../outside.txt","a\\b.txt"))assertThrows(IOException.class,()->TextFiles.unpack(tar(name,new byte[0],TarConstants.LF_NORMAL)));
  for(byte type:new byte[]{TarConstants.LF_SYMLINK,TarConstants.LF_LINK,TarConstants.LF_FIFO})assertThrows(IOException.class,()->TextFiles.unpack(tar("link.txt",new byte[0],type)));
  assertThrows(IOException.class,()->TextFiles.unpack(tar("large.txt",new byte[TextFiles.TOTAL+1],TarConstants.LF_NORMAL)));
  assertThrows(IllegalArgumentException.class,()->TextFiles.content("binary.txt",Map.of("binary.txt",new byte[]{(byte)0xff})));
 }
 @Test void runnerStagesReadOnlyInitialsAndCollectsBoundedOutput()throws Exception{
  Path archive=temp.resolve("out.tar");Files.write(archive,tar("./result.txt","generado".getBytes(),TarConstants.LF_NORMAL));Path log=temp.resolve("args.txt"),script=temp.resolve("podman");
  Files.writeString(script,"#!/bin/sh\nprintf '%s\n' \"$*\" >> '"+log+"'\ncase \"$1\" in\n run) while [ \"$#\" -gt 0 ]; do case \"$1\" in *:/submission:ro) root=${1%:/submission:ro}; test -f \"$root/examen/Entorno.java\" || exit 2; test -f \"$root/entrada/inicio.txt\" || exit 2; test -f \"$root/salida/antes.txt\" || exit 2; echo \"$root\" > '"+temp.resolve("root")+"';; esac; shift; done; echo container;;\n exec) if [ \"$3\" = tar ]; then cat '"+archive+"'; else echo OK; fi;;\n rm) exit 0;;\nesac\n");script.toFile().setExecutable(true);
  var w=new JavaWorkspaces.Workspace(Map.of("inicio.txt","inicial".getBytes()));w.output.set(Map.of("antes.txt","anterior".getBytes()));var runner=new Runner(script.toString(),"java-image","python-image");var result=runner.executeJavaFiles(List.of(new JavaProject.Source("Main.java","package examen; class Main {}")),"",w);
  assertEquals("OK\n",result.result().output());assertEquals("generado",new String(result.files().get("result.txt")));assertEquals("",result.fileWarning());String args=Files.readString(log);assertTrue(args.contains(":/entrada:ro"));assertTrue(args.contains("--tmpfs=/salida:rw,nosuid,nodev,noexec,size=1m"));assertTrue(args.contains("rm -f exam-"));assertFalse(Files.exists(Path.of(Files.readString(temp.resolve("root")).strip())));
 }
 @Test void pythonRunnerStagesInitialsAndCollectsSessionOutput()throws Exception{
  Path archive=temp.resolve("out.tar");Files.write(archive,tar("./result.txt","generado".getBytes(),TarConstants.LF_NORMAL));Path log=temp.resolve("args.txt"),script=temp.resolve("podman");
  Files.writeString(script,"#!/bin/sh\nprintf '%s\n' \"$*\" >> '"+log+"'\ncase \"$1\" in\n run) while [ \"$#\" -gt 0 ]; do case \"$1\" in *:/submission:ro) root=${1%:/submission:ro}; test -f \"$root/main.py\" || exit 2; test -f \"$root/entrada/inicio.txt\" || exit 2; test -f \"$root/salida/antes.txt\" || exit 2; echo \"$root\" > '"+temp.resolve("root")+"';; esac; shift; done; echo container;;\n exec) if [ \"$3\" = tar ]; then cat '"+archive+"'; else echo OK; fi;;\n rm) exit 0;;\nesac\n");script.toFile().setExecutable(true);
  var w=new JavaWorkspaces.Workspace(Map.of("inicio.txt","inicial".getBytes()));w.output.set(Map.of("antes.txt","anterior".getBytes()));var runner=new Runner(script.toString(),"java-image","python-image");var result=runner.executePythonFiles("print(1)","",w);
  assertEquals("OK\n",result.result().output());assertEquals("generado",new String(result.files().get("result.txt")));assertEquals("",result.fileWarning());String args=Files.readString(log);assertTrue(args.contains(":/entrada:ro"));assertTrue(args.contains("--tmpfs=/salida:rw,nosuid,nodev,noexec,size=1m"));assertTrue(args.contains("python-image"));assertTrue(args.contains("/opt/run-python.sh"));assertTrue(args.contains("rm -f exam-"));assertFalse(Files.exists(Path.of(Files.readString(temp.resolve("root")).strip())));
 }
 @Test void pythonRunnerStagesAllModulesInOneReadOnlyProject()throws Exception{
  Path archive=temp.resolve("empty.tar");Files.write(archive,tar("./result.txt","ok".getBytes(),TarConstants.LF_NORMAL));Path script=temp.resolve("podman-multi");
  Files.writeString(script,"#!/bin/sh\ncase \"$1\" in\n run) while [ \"$#\" -gt 0 ]; do case \"$1\" in *:/submission:ro) root=${1%:/submission:ro}; test -f \"$root/main.py\" && test -f \"$root/ayuda.py\" || exit 2;; esac; shift; done; echo container;;\n exec) if [ \"$3\" = tar ]; then cat '"+archive+"'; else echo OK; fi;;\n rm) exit 0;;\nesac\n");script.toFile().setExecutable(true);
  var runner=new Runner(script.toString(),"java-image","python-image");var files=List.of(new JavaProject.Source("main.py","from ayuda import valor\nprint(valor)"),new JavaProject.Source("ayuda.py","valor = 7"));var result=runner.runJob("python",files,files.get(0).code(),"",new JavaWorkspaces.Workspace(Map.of()),null);assertEquals(0,result.result().exitCode());assertEquals("OK\n",result.result().output());
 }

}
