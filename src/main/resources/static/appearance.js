// This script is included only in student pages, never in Web preview documents.
let appearanceBusy=false,appearancePolicy='light',appearanceChoice='light';
const appearanceSelect=document.getElementById('student-appearance');
try{if(appearanceSelect&&sessionStorage.getItem(appearanceStorageKey)==='dark')appearanceChoice='dark';}catch{}
function applyStudentAppearance(){
 const theme=appearancePolicy==='both'?appearanceChoice:appearancePolicy;
 const root=document.documentElement;
 if(root.dataset.studentTheme!==theme){
  root.dataset.studentTheme=theme;
  if(typeof updateNetworkTheme==='function')updateNetworkTheme();
 }
 if(appearanceSelect){
  appearanceSelect.value=theme;
  document.getElementById('student-appearance-option').hidden=appearancePolicy!=='both';
  if(typeof renderExecutionOptions==='function')renderExecutionOptions();
 }
}
if(appearanceSelect)appearanceSelect.onchange=()=>{
 if(appearancePolicy!=='both')return;
 appearanceChoice=appearanceSelect.value==='dark'?'dark':'light';
 try{sessionStorage.setItem(appearanceStorageKey,appearanceChoice);}catch{}
 applyStudentAppearance();
};
async function refreshAppearance(){
 if(appearanceBusy)return;appearanceBusy=true;
 try{
  const response=await fetch((globalThis.Aula?globalThis.Aula.url('/api/appearance'):'/api/appearance'),{cache:'no-store'});
  if(!response.ok)return;
  const setting=await response.json();
  appearancePolicy=['dark','both'].includes(setting.theme)?setting.theme:'light';
  applyStudentAppearance();
 }catch{/* Keep the last applied theme when offline. */}
 finally{appearanceBusy=false;}
}
refreshAppearance();
setInterval(()=>{if(!document.hidden)refreshAppearance();},10000);
document.addEventListener('visibilitychange',()=>{if(!document.hidden)refreshAppearance();});
