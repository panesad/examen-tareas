"""Only the exercise directory is added to isolated Python's module search path."""
import runpy
import sys
sys.path.insert(0, '/submission')
sys.argv[:] = ['/submission/main.py']
runpy.run_path('/submission/main.py', run_name='__main__')
