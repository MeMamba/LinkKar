'use strict';
const $=id=>document.getElementById(id);
let session=null, register=true, page=0, current=[], selected=null;
try {session=JSON.parse(sessionStorage.getItem('linkkar-session')||'null');} catch {}
function message(id,text='',ok=false){const e=$(id);e.textContent=text;e.classList.toggle('ok',ok);}
function setAuth(isRegister){
  register=isRegister;$('tab-register').classList.toggle('selected',register);$('tab-login').classList.toggle('selected',!register);
  $('name-label').hidden=!register;$('name').required=register;$('password').minLength=register?12:1;$('password').autocomplete=register?'new-password':'current-password';
  $('auth-title').textContent=register?'Get started':'Welcome back';$('auth-subtitle').textContent=register?'Create your free LinkKar workspace.':'Sign in to manage your links.';
  $('auth-submit').textContent=register?'Create account →':'Sign in →';message('auth-error');
}
function logout(){session=null;sessionStorage.removeItem('linkkar-session');selected=null;page=0;current=[];$('dashboard').hidden=true;$('auth').hidden=false;$('logout').hidden=true;$('auth-form').reset();setAuth(false);}
async function api(path,options={},auth=true){
  const headers={'Accept':'application/json',...(options.body?{'Content-Type':'application/json'}:{})};
  if(auth&&session?.token)headers.Authorization='Bearer '+session.token;
  const response=await fetch(path,{...options,headers,cache:'no-store'});
  if(response.status===401&&auth){logout();throw new Error('Session expired. Sign in again.');}
  if(!response.ok){let data;try{data=await response.json();}catch{}throw new Error(data?.detail||data?.message||('Request failed ('+response.status+')'));}
  return response.status===204?null:response.json();
}
function showDashboard(){
  $('auth').hidden=true;$('dashboard').hidden=false;$('logout').hidden=false;$('greeting').textContent='Welcome, '+session.name+'. Manage and track your short links.';
  $('analytics-content').hidden=true;$('analytics-empty').hidden=false;message('analytics-error');loadLinks();
}
$('tab-register').onclick=()=>setAuth(true);$('tab-login').onclick=()=>setAuth(false);$('logout').onclick=logout;
$('auth-form').onsubmit=async e=>{
  e.preventDefault();const btn=$('auth-submit');btn.disabled=true;message('auth-error');
  const body={email:$('email').value.trim(),password:$('password').value};if(register)body.name=$('name').value.trim();
  try{session=await api('/api/v1/auth/'+(register?'register':'login'),{method:'POST',body:JSON.stringify(body)},false);sessionStorage.setItem('linkkar-session',JSON.stringify(session));$('password').value='';showDashboard();}
  catch(err){message('auth-error',err.message);}finally{btn.disabled=false;}
};
$('create-form').onsubmit=async e=>{
  e.preventDefault();const btn=$('create-submit');btn.disabled=true;message('create-message');
  const body={originalUrl:$('destination').value.trim(),customAlias:$('alias').value.trim(),expiresAt:$('expiry').value?new Date(Date.now()+Number($('expiry').value)*86400000).toISOString():null};
  try{const link=await api('/api/v1/urls',{method:'POST',body:JSON.stringify(body)});message('create-message','Created: '+link.shortUrl,true);$('create-form').reset();page=0;await loadLinks();await loadAnalytics(link);}
  catch(err){message('create-message',err.message);}finally{btn.disabled=false;}
};
function el(tag,cls,text){const n=document.createElement(tag);if(cls)n.className=cls;if(text!==undefined)n.textContent=text;return n;}
function button(text,cb){const b=el('button','secondary mini',text);b.type='button';b.onclick=cb;return b;}
async function copy(text){if(navigator.clipboard)await navigator.clipboard.writeText(text);else{const n=el('textarea');n.value=text;document.body.append(n);n.select();if(!document.execCommand('copy'))throw new Error('Copy unavailable');n.remove();}}
function render(){
  const target=$('links');target.replaceChildren();const search=$('search').value.toLowerCase();
  const visible=current.filter(x=>(x.code+' '+x.destination).toLowerCase().includes(search));
  if(!visible.length)target.append(el('div','empty',search?'No matching links on this page.':'No links yet. Create your first short link above.'));
  for(const link of visible){
    const row=el('article','link-row'),head=el('div','link-top'),name=el('button','link-name',link.shortUrl);name.type='button';name.title=link.shortUrl;name.onclick=()=>loadAnalytics(link);
    head.append(name,el('span','status'+(link.status==='ACTIVE'?'':' inactive'),link.status));
    const dest=el('div','link-dest',link.destination);dest.title=link.destination;
    const actions=el('div','link-actions');actions.append(el('span','small muted',link.clicks+' clicks'));
    const copyBtn=button('Copy',async()=>{try{await copy(link.shortUrl);copyBtn.textContent='Copied!';setTimeout(()=>copyBtn.textContent='Copy',1500);}catch(err){message('create-message',err.message);}});
    const open=button('Open ↗',()=>window.open(link.shortUrl,'_blank','noopener,noreferrer'));
    const disable=button('Disable',async()=>{if(!confirm('Disable this link? It will no longer redirect.'))return;try{await api('/api/v1/urls/'+link.id,{method:'DELETE'});await loadLinks();if(selected?.id===link.id)await loadAnalytics(link);}catch(err){message('create-message',err.message);}});
    disable.disabled=link.status!=='ACTIVE';open.disabled=link.status!=='ACTIVE';actions.append(copyBtn,open,disable);row.append(head,dest,actions);target.append(row);
  }
  $('total-links').textContent=current.length;$('active-links').textContent=current.filter(x=>x.status==='ACTIVE').length;$('total-clicks').textContent=current.reduce((n,x)=>n+x.clicks,0).toLocaleString();$('page-label').textContent='Page '+(page+1);$('prev').disabled=page===0;$('next').disabled=current.length<25;
}
async function loadLinks(){try{current=await api('/api/v1/urls?page='+page+'&size=25');render();}catch(err){$('links').replaceChildren(el('div','empty',err.message));}}
$('search').oninput=render;$('refresh').onclick=()=>{loadLinks();if(selected)loadAnalytics(selected);};$('prev').onclick=()=>{if(page>0){page--;loadLinks();}};$('next').onclick=()=>{page++;loadLinks();};
let chartVersion=0;
async function loadAnalytics(link){
  selected=link;const version=++chartVersion;message('analytics-error');$('analytics-empty').hidden=true;$('analytics-content').hidden=true;
  try{const data=await api('/api/v1/urls/'+link.id+'/analytics?days='+$('range').value);if(version!==chartVersion)return;
    $('analytics-code').textContent=link.shortUrl;$('analytics-total').textContent=data.totalClicks.toLocaleString();$('analytics-content').hidden=false;
    drawChart(data.daily);$('daily-summary').textContent=data.daily.reduce((a,d)=>a+d.clicks,0)+' clicks in the selected period · UTC dates.';
  }catch(err){if(version===chartVersion)message('analytics-error',err.message);}
}
function drawChart(daily){
  const canvas=$('chart'),ctx=canvas.getContext('2d');const w=canvas.width,h=canvas.height,left=35,right=12,top=15,bottom=33,plotW=w-left-right,plotH=h-top-bottom;
  const max=Math.max(1,...daily.map(d=>d.clicks));ctx.clearRect(0,0,w,h);ctx.font='12px system-ui';ctx.textAlign='right';
  for(let i=0;i<=4;i++){const y=top+plotH*i/4;ctx.strokeStyle='#dce3dc';ctx.beginPath();ctx.moveTo(left,y);ctx.lineTo(w-right,y);ctx.stroke();ctx.fillStyle='#67766e';if(i===0||i===4)ctx.fillText(i===0?max:'0',left-7,y+4);}
  const step=plotW/daily.length;
  daily.forEach((d,i)=>{const height=d.clicks/max*plotH;ctx.fillStyle='#16845b';ctx.fillRect(left+i*step+step*.18,top+plotH-height,step*.64,height);if(i===0||i===daily.length-1||(daily.length>7&&i%7===0)){ctx.textAlign=i===0?'left':i===daily.length-1?'right':'center';ctx.fillStyle='#67766e';ctx.fillText(d.date.slice(5),left+i*step+step/2,h-8);}});
  canvas.setAttribute('aria-label','Daily clicks: '+daily.map(d=>d.date+' '+d.clicks).join(', '));
}
$('range').onchange=()=>{if(selected)loadAnalytics(selected);};
$('report-open').onclick=()=>{$('report-dialog').showModal();message('report-message');};$('report-close').onclick=()=>$('report-dialog').close();
$('report-form').onsubmit=async e=>{e.preventDefault();try{await api('/api/v1/reports',{method:'POST',body:JSON.stringify({code:$('report-code').value.trim(),reason:$('report-reason').value.trim()})},false);message('report-message','Report submitted for review.',true);$('report-form').reset();}catch(err){message('report-message',err.message);}};
if(session?.token)showDashboard();else setAuth(true);
