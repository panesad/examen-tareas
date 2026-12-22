#!/usr/bin/env python3
"""Pruebas del instalador sin modificar MySQL ni necesitar sudo."""
import unittest,importlib.util,pathlib,tempfile,os,subprocess,contextlib,io
from unittest.mock import patch
spec=importlib.util.spec_from_file_location('installer',pathlib.Path(__file__).with_name('setup-task-sql.py'));installer=importlib.util.module_from_spec(spec);spec.loader.exec_module(installer)
class SetupTest(unittest.TestCase):
    def test_scoped_coordinator_and_private_credentials(self):
        with tempfile.TemporaryDirectory() as directory:
            target=pathlib.Path(directory)/'sql.properties';commands=[]
            def run(cmd,**kwargs):
                commands.append(kwargs['input'])
                return subprocess.CompletedProcess(cmd,0,'8.0.46\t0\n' if len(commands)==1 else '','')
            with patch.dict(os.environ,{'TASK_SQL_CREDENTIALS_FILE':str(target)}),patch.object(installer.subprocess,'run',side_effect=run),contextlib.redirect_stdout(io.StringIO()): installer.setup()
            props=dict(line.split('=',1) for line in target.read_text().splitlines());self.assertEqual(props['user'],props['prefix']+'admin');self.assertRegex(props['prefix'],r'^et[a-f0-9]{8}$');self.assertEqual(target.stat().st_mode&0o777,0o600);self.assertIn('ON `'+props['prefix']+'%`.*',commands[1]);self.assertIn('WITH GRANT OPTION',commands[1]);self.assertNotIn('examen_sql',commands[1]);self.assertNotIn('arboles',commands[1])
    def test_existing_credentials_never_recreate_accounts(self):
        with tempfile.TemporaryDirectory() as directory:
            target=pathlib.Path(directory)/'sql.properties';target.write_text('original')
            with patch.dict(os.environ,{'TASK_SQL_CREDENTIALS_FILE':str(target)}),patch.object(installer.subprocess,'run') as run:
                with self.assertRaises(RuntimeError): installer.setup()
                run.assert_not_called();self.assertEqual(target.read_text(),'original')
    def test_upgrade_scoped_and_preserves_credentials(self):
        with tempfile.TemporaryDirectory() as directory:
            target=pathlib.Path(directory)/'sql.properties'
            content='prefix=etabcdef12\nuser=etabcdef12admin\npassword=original\n'
            target.write_text(content)
            responses=[subprocess.CompletedProcess([],0,'8.0.46\t0\n',''),subprocess.CompletedProcess([],0,'','')]
            with patch.dict(os.environ,{'TASK_SQL_CREDENTIALS_FILE':str(target)}),patch.object(installer.subprocess,'run',side_effect=responses) as run,contextlib.redirect_stdout(io.StringIO()):
                installer.setup(upgrade=True)
            query=run.call_args.kwargs['input']
            self.assertIn('GRANT CREATE VIEW,SHOW VIEW,CREATE ROUTINE,ALTER ROUTINE,EXECUTE',query)
            self.assertIn('ON `etabcdef12%`.*',query)
            self.assertEqual(target.read_text(),content)
    def test_partial_revokes_fails_without_mutations(self):
        with tempfile.TemporaryDirectory() as directory:
            target=pathlib.Path(directory)/'sql.properties'
            with patch.dict(os.environ,{'TASK_SQL_CREDENTIALS_FILE':str(target)}),patch.object(installer.subprocess,'run',return_value=subprocess.CompletedProcess([],0,'8.0.46\t1\n','')) as run:
                with self.assertRaises(RuntimeError): installer.setup()
                self.assertEqual(run.call_count,1);self.assertFalse(target.exists())
if __name__=='__main__': unittest.main()
