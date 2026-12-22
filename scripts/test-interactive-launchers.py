#!/usr/bin/env python3
"""Checks real Python input() and Java Scanner prompts using pipes, without Podman."""
import os
import selectors
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MARK = b"\x1eEXAM:smoke\x1f"


def check(command, turns, tail):
    with subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, bufsize=0) as proc:
        try:
            with selectors.DefaultSelector() as sel:
                sel.register(proc.stdout, selectors.EVENT_READ)
                pending = b""
                for expected, line in turns:
                    while MARK not in pending:
                        assert sel.select(5), "No llegó la petición de entrada"
                        chunk = os.read(proc.stdout.fileno(), 4096)
                        assert chunk, pending
                        pending += chunk
                    prompt, pending = pending.split(MARK, 1)
                    assert prompt == expected, prompt
                    proc.stdin.write(line + b"\n")
            assert pending + proc.communicate(timeout=5)[0] == tail
            assert proc.returncode == 0
        finally:
            if proc.poll() is None:
                proc.kill()


with tempfile.TemporaryDirectory() as temporary:
    path = Path(temporary)
    main = path / "main.py"
    main.write_text('a = int(input("Edad: "))\nwhile a < 0:\n    a = int(input("No válida: "))\nprint(a)\n', encoding="utf-8")
    wrapper = path / "interactive.py"
    wrapper.write_text((ROOT / "containers/python/interactive.py").read_text().replace(
        '"/submission/main.py"', repr(str(main))), encoding="utf-8")
    check([sys.executable, "-I", "-B", "-u", str(wrapper), "smoke"],
          [(b"Edad: ", b"-2"), ("No válida: ".encode(), b"18")], b"18\n")
    java = path / "Main.java"
    java.write_text("""
        package examen;
        import java.util.Scanner;
        public class Main {
          public static void main(String[] args) {
            var in=new Scanner(System.in);
            System.out.print("Edad: ");
            int a=in.nextInt(), b=in.nextInt();
            System.out.print("Total " + (a+b) + ". Confirmar: ");
            System.out.println(in.next());
          }
        }
        """, encoding="utf-8")
    home = os.environ.get("JAVA_HOME")
    compiler = str(Path(home) / "bin/javac") if home else "javac"
    runtime = str(Path(home) / "bin/java") if home else "java"
    subprocess.run([compiler, "-d", str(path), str(java),
                    str(ROOT / "containers/java/ExamInteractive.java")], check=True)
    check([runtime, "-cp", str(path), "ExamInteractive", "smoke"],
          [(b"Edad: ", b"3 4"), (b"Total 7. Confirmar: ", b"si")], b"si\n")
print("OK: Python input() y Java Scanner reciben líneas en el mismo proceso.")
