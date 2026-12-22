#!/usr/bin/env python3
import unittest,tempfile,pathlib,shutil,importlib.util,os,io,contextlib
from unittest.mock import patch
class SetupMailTest(unittest.TestCase):
 def test_private_file_preserves_special_password_without_printing_it(self):
  original=os.getcwd()
  with tempfile.TemporaryDirectory()as directory:
   root=pathlib.Path(directory);(root/'scripts').mkdir();script=root/'scripts/setup-mail.py';shutil.copyfile(pathlib.Path(__file__).with_name('setup-mail.py'),script)
   spec=importlib.util.spec_from_file_location('mail_setup_test',script);module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
   secret='päss #\\😀';output=io.StringIO()
   try:
    with patch('builtins.input',side_effect=['','','','profesor.uno','']),patch.object(module.getpass,'getpass',return_value=secret),contextlib.redirect_stdout(output):module.main()
    file=root/'config/mail.properties';text=file.read_text('ascii');self.assertEqual(file.stat().st_mode&0o777,0o600);self.assertIn('host=smtp.educa.madrid.org',text);self.assertIn('ssl=true',text);self.assertIn('\\ud83d\\ude00',text);self.assertNotIn(secret,output.getvalue());before=file.read_bytes()
    with patch('builtins.input',return_value='NO'):module.main()
    self.assertEqual(before,file.read_bytes())
   finally:os.chdir(original)
if __name__=='__main__':unittest.main()
