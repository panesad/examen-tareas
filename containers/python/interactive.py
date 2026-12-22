import builtins
import runpy
import sys
import threading

console = sys.stdout
marker = "\x1eEXAM:" + sys.argv[1] + "\x1f"
keyboard = sys.stdin
sys.argv[:] = ["/submission/main.py"]

lock = threading.Lock()

def interactive_input(prompt=""):
    with lock:
        console.write(str(prompt))
        console.flush()
        sys.stderr.flush()
        console.write(marker)
        console.flush()
        line = keyboard.readline()
        if not line:
            raise EOFError("EOF when reading a line")
        return line.removesuffix("\n").removesuffix("\r")

sys.path.insert(0, '/submission')
builtins.input = interactive_input
runpy.run_path("/submission/main.py", run_name="__main__")
