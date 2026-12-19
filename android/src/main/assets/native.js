'use strict';
const render=show,rawEdit=edit,source=JSON.parse(localStorage.getItem('sync')||'{}')
let message='Conecte seu Galaxy',count=0
function receiveHealth(rows,n){
 count=n
 if(n>0){
  for(let [d,row] of Object.entries(rows))source[d]=row
  localStorage.setItem('sync',JSON.stringify(source))
 }
 message=n<0?'Falha na leitura. Verifique a Conexão Saúde.':n===0?'Autorize a leitura para importar.':n+'/3 permissões • '+Object.keys(rows).length+' dias com dados nos últimos 7 • '+new Date().toLocaleTimeString('pt-BR')
 $('statusText').textContent=n>0?'✓ Conexão Saúde':'Android • 2.1'
 if(data&&[0,4].includes(tab))show(tab)
}
function combined(){
 let r={...data.r}
 for(let [d,row] of Object.entries(source)){
  let z={t:'',note:'',...r[d]}
  for(let key of ['s','k','p','m'])if(z[key]==null&&Number.isFinite(row[key]))z[key]=row[key]
  if(row.force&&!z.t)z.t='Força'
  r[d]=z
 }
 return r
}
backup=()=>Ritmo.download(JSON.stringify({...data,health:source}))
const loadOriginal=loadFile
loadFile=async el=>{
 if(!el.files.length)return
 try{
 let v=JSON.parse(await el.files[0].text())
 if(v.health){
  for(let [d,row] of Object.entries(v.health)){
   if(!/^\d{4}-\d\d-\d\d$/.test(d)||!row||typeof row!=='object'||Object.values(row).some(n=>!Number.isSafeInteger(n)||n<0))throw Error()
  }
 }
 let original=save
 save=next=>{
  Object.keys(source).forEach(k=>delete source[k])
  Object.assign(source,v.health||{})
  localStorage.setItem('sync',JSON.stringify(source))
  original(next)
 }
 try{await loadOriginal(el)}finally{save=original}
 }catch{alert('Não foi possível restaurar.')}
}
edit=d=>{
 tab=1;rawEdit(d)
 const z=source[d]||{}
 for(let k of ['s','m','p','k'])if(z[k]!=null)$(k).placeholder='Auto · '+z[k]
 $('entry').insertAdjacentHTML('afterbegin','<small>Pode salvar só o peso. Valores digitados têm prioridade sobre a importação.</small>')
 if(z.force)$('t').options[0].text='Força detectada'
}
show=(i=0)=>{
 if(!data||i===1)return render(i)
 const original=data,r=combined()
 try{data={...data,r};render(i)}finally{data=original}
 const panel='<article><h2>Conexão Saúde</h2><p>'+message+'</p><button onclick="Ritmo.refresh()">Atualizar últimos 7 dias</button>'+(count<3?'<p>Leitura opcional de passos, treinos e alimentação ao abrir o app. Dados locais.</p><button class=go onclick="Ritmo.authorize()">Escolher permissões</button>':'')+'</article>'
 if(i===4){
  $('app').lastElementChild.remove()
  $('app').insertAdjacentHTML('beforeend',panel+'<button onclick="Ritmo.policy()">Privacidade</button>');return
 }
 const days=Object.keys(r).sort()
 const pics=days.filter(d=>r[d].f)
 const training=days.filter(d=>r[d].t)
 let xp=training.length*50+days.filter(d=>r[d].m>0).length*25
 if(i===2){
  $('app').querySelector('h1').insertAdjacentHTML('afterend','<article><strong>Nível '+(1+Math.floor(xp/250))+' • '+xp+' XP</strong><progress max=250 value="'+xp%250+'"></progress><small>+50 por dia de musculação • +25 por dia de bike</small></article>')
  if(pics.length>=2)$('app').insertAdjacentHTML('beforeend','<details><summary>Primeira e última foto</summary><div class=grid>'+[pics[0],pics.at(-1)].map(d=>'<div>'+br(d)+'<img src="'+r[d].f+'"></div>').join('')+'</div></details>')
 }
 if(i!==0)return
 const pending=days.filter(d=>source[d]?.other&&!r[d].t&&day(today())-day(d)<7)
 const w=r[days.filter(d=>r[d].w).at(-1)]?.w??data.b
 $('app').querySelector('.hero').insertAdjacentHTML('beforeend','<p>Faltam '+fmt(Math.max(0,w-data.g))+' kg • Extra '+fmt(data.x)+' kg</p>')
 $('app').querySelector('.go').insertAdjacentHTML('afterend','<small>'+message+'</small>'+pending.map(d=>'<section class=row>Outro treino · '+br(d)+'<button onclick="edit(\''+d+'\')">Foi A, B ou C?</button></section>').join(''))
 $('app').insertAdjacentHTML('beforeend',panel)
}
$('statusText').textContent='Android • 2.1'

// Top-level tabs return to Hoje. A detail editor remembers its list context.
let returnList=null,initialForm=''
function formState(){
 const f=$('entry')
 return f?JSON.stringify(Array.from(f.elements,e=>[e.value,e.checked])):''
}
const openEditor=edit,openTab=show
edit=d=>{
 if(tab===3)returnList={filter:$('filter').value,y:scrollY}
 else if(tab!==1)returnList=null
 openEditor(d)
 initialForm=formState()
}
show=(i=0)=>{
 returnList=null
 openTab(i)
}
window.ritmoBack=()=>{
 if(tab===1&&$('entry')&&initialForm!==formState()&&!confirm('Descartar alterações que ainda não foram salvas?'))return true
 if(tab===1&&returnList){
  const previous=returnList
  show(3)
  $('filter').value=previous.filter
  $('filter').onchange()
  scrollTo(0,previous.y)
  return true
 }
 const expanded=Array.from(document.querySelectorAll('main details[open]')).pop()
 if(expanded){expanded.open=false;return true}
 if(tab!==0){show(0);return true}
 return false
}
