'use strict';
const $=id=>document.getElementById(id), act=(id,fn)=>{if($(id))$(id).onclick=fn;};
const esc=s=>String(s==null?'':s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const ico=(id,cls='ico')=>`<svg class="${cls}"><use href="#${id}"/></svg>`;
const btn=(id,text,cls='dark',symbol='')=>`<button id="${id}" class="${cls}">${symbol?ico(symbol):''}${text}</button>`;
const actions=(a,b='')=>`<div class="actions">${a}${b}</div>`;
const parse=JSON.parse, money=n=>'$'+Number(n).toLocaleString('en-US'), num=n=>Number(n).toLocaleString('en-US');
const list=(which,m='',model='',y=0)=>parse(Native.list(which,m,model,+y));
const since=(a,b)=>a==b?String(a):a+'–'+b;
const key=t=>String(t||'').toLowerCase().replace(/[^a-z0-9+]/g,'');
const isMatch=(a,b)=>key(a)===key(b);
let camera='waiting',vinMode=false,busy=false,request=0,holding=0,holdStarted=0,timer=0,boxTimeout=0;
let record=null,pending=null,photo='',page=0,modal='',isSavedView=false,changed=false,fromShot=0;
function toast(text){if(!text)return;clearTimeout(timer);$('toast').textContent=text;$('toast').hidden=false;timer=setTimeout(()=>$('toast').hidden=true,3100);}
function showBusy(text){
  busy=!!text;$('loading').hidden=!busy;$('busyText').textContent=text||'';
  if(busy)$('toast').hidden=true;
  $('loading').style.backgroundImage='';
}
function clearBox(){
  $('target').removeAttribute('style');$('target').classList.remove('lock');
}
function preview(){
  let active=!record&&!modal;
  Native.preview(active,active&&!vinMode&&!busy);
  if(!active||vinMode)clearBox();
}
function hideSheet(){
  if(document.activeElement)document.activeElement.blur();
  modal='';$('scrim').hidden=true;$('sheet').innerHTML='';preview();
}
function sheet(name,title,html){
  modal=name;
  $('sheet').innerHTML=`<header><h2>${esc(title)}</h2><button id="dismiss" aria-label="Close" class="round">${ico('close')}</button></header>`+html;
  $('scrim').hidden=false;$('sheet').scrollTop=0;act('dismiss',hideSheet);preview();
}
$('scrim').onclick=e=>{if(e.target===$('scrim'))hideSheet();};
function reset(){
  isSavedView=false;changed=false;request++;Native.clear(request);record=null;pending=null;photo='';fromShot=0;page=0;
  $('result').hidden=true;$('result').innerHTML='';$('scanner').hidden=false;showBusy('');hideSheet();
}
function cancel(){showBusy('');++request;if(!record&&!pending)Native.clear(request);preview();}
window.back=function(){
  if(busy){cancel();return true;}
  if(modal){hideSheet();return true;}
  if(record){let prev=isSavedView;reset();if(prev)collection();return true;}
  if(pending){restorePhoto();return true;}
  if(vinMode){mode(false);return true;}
  return false;
};
function mode(v){
  $('saved').innerHTML=pending?ico('left')+'Back':ico('stack')+'Collection';
  vinMode=v;clearBox();
  $('vehicle').classList.toggle('selected',!v);$('vinMode').classList.toggle('selected',v);
  $('scanner').classList.toggle('vin',v);
  $('hint').innerHTML=v?'Hold to scan <strong>VIN barcode</strong>':'Hold to <strong>WAiNK it</strong>';
  $('manual').textContent=v?'Type VIN':'Manual';preview();
}
function startCapture(source){
  if(busy)return;
  if(source==='camera'&&camera!=='on'){Native.control('allow');return;}
  showBusy(vinMode?'Reading VIN barcode':'Scanning vehicle');
  Native.capture(source,vinMode,++request);
}
function release(hint){
  let short=holding&&Date.now()-holdStarted<600;clearTimeout(holding);holding=0;
  $('scanner').classList.remove('holding');
  if(hint&&short)toast(vinMode?'Hold over a VIN barcode':'Hold until the ring fills');
}
function press(e){
  if(!e.isPrimary||e.button!==0||holding||record||modal||busy||camera!=='on')return;
  e.preventDefault();
  e.currentTarget.setPointerCapture(e.pointerId);holdStarted=Date.now();
  $('scanner').classList.add('holding');
  holding=setTimeout(()=>{release(false);startCapture('camera');},660);
}
for(const id of ['touch','shutter']){
  $(id).onpointerdown=press;$(id).onpointerup=()=>release(true);$(id).onpointercancel=()=>release(false);
  $(id).oncontextmenu=e=>e.preventDefault();
}
act('shutter',e=>{if(e.detail===0)startCapture('camera');});
act('vehicle',()=>pending?restorePhoto():mode(false));act('vinMode',()=>mode(true));act('photos',()=>startCapture('gallery'));
act('manual',()=>vinMode?vinEntry(''):editor(true));act('saved',()=>collection());
act('flash',()=>Native.control('torch'));act('zoom',()=>Native.control('zoom'));
act('cancelBusy',cancel);act('allow',()=>Native.control('allow'));act('help',help);
window.receive=function(type,d){
  if(d&&d.id!=null&&d.id!==request)return;
  switch(type){
    case 'pause':release(false);break;
    case 'camera':{
      camera=d.state;let off=camera!=='on';
      $('disabled').hidden=!off;$('scanner').classList.toggle('off',off);$('shutter').disabled=off;
      $('flash').hidden=off||!d.flash;$('flash').classList.toggle('on',!!d.torch);$('zoom').hidden=off||d.max<=100;
      $('zoom').textContent=(Math.round(d.zoom/10)/10)+'×';
      $('reason').textContent=camera==='error'?'Try reopening the camera, or choose a photo.':'Allow camera access to scan, or choose Photos or Manual below.';
      $('allow').textContent=camera==='error'?'Retry camera':'Enable camera';break;
    }
    case 'bearing':
      $('compass').hidden=false;$('heading').textContent=['N','NE','E','SE','S','SW','W','NW'][Math.round(d/45)%8]+'  '+d+'°';
      $('bear').style.backgroundPositionX=(-d*2)+'px';break;
    case 'box':{
      if(vinMode||modal||record||busy||holding)return;
      clearTimeout(boxTimeout);
      if(!d.w){boxTimeout=setTimeout(clearBox,350);break;}
      let t=$('target');t.classList.add('lock');
      t.style.left=(d.x+d.w/2)*100+'%';t.style.top=(d.y+d.h/2)*100+'%';
      t.style.width=Math.min(98,d.w*100+5)+'%';t.style.height=Math.min(94,d.h*100+4)+'%';
      boxTimeout=setTimeout(clearBox,2200);break;
    }
    case 'toast':toast(d);break;
    case 'freeze':if(request===d&&busy){fromShot=d;$('loading').style.backgroundImage=`linear-gradient(#11112395,#0a0a19b8),url(frame.jpg?${d})`;}break;
    case 'data':if(d&&record&&!modal)render();break;
    case 'problem':showBusy('');toast(d.message);preview();break;
    case 'barcode':showBusy('');vinEntry(d.value,!d.value);break;
    case 'found':
      showBusy(''); photo='frame.jpg?'+d.id;
      if(!d.matches.length){
        sheet('empty','No clear match',`<p>Fit one car in the frame, with its front or rear corner in view. This model may also be outside the photo catalog.</p>${actions(btn('again','Try again'),btn('pick','Enter car','light'))}`);
        act('again',()=>{photo='';hideSheet();});act('pick',()=>editor(true,true));return;
      }
      chooseMatch(d.matches,0,d.uncertain);break;
    case 'vfail':
      showBusy('');if($('vinMessage')){$('vinMessage').textContent=d.error;$('vinMessage').classList.add('err');}else toast(d.error);break;
    case 'vin':
      showBusy('');
      if(pending){record=pending;pending=null;mode(false);}
      if(record&&record.source==='Photo'&&isMatch(record.make,d.make)&&isMatch(record.model,d.model)){
        if(record.saved){ d.saved=record.saved;d.hasPhoto=record.hasPhoto;changed=true; }
        d.miles=record.miles;
      }else{ photo='';isSavedView=false;changed=false;d.miles=-1; }
      delete d.id;d.source='VIN';d.trim='';
      if(d.factoryTrim)d.trim=list('trim',d.make,d.model,d.year).find(t=>isMatch(t,d.factoryTrim))||'';
      showResult(d);break;
  }
};
function chooseMatch(matches,i,flag){
  let car=Object.assign({},matches[i],{matches:matches,choice:i,uncertain:flag||i!==0,source:'Photo',year:0,miles:-1,trim:''});
  if(record&&record.saved){car.saved=record.saved;car.hasPhoto=record.hasPhoto;changed=true;}
  if(car.start===car.end)car.year=car.start;
  showResult(car);
}
function showResult(car){
  record=car;page=0;hideSheet();$('scanner').hidden=true;$('result').hidden=false;render();
}
function restorePhoto(){
  const c=pending;pending=null;mode(false);showResult(c);
}
function vinEntry(code,missing=false){
  sheet('vin','Look up a VIN',`<p>Enter a 17-character U.S. VIN or scan the barcode on the door label.</p>
    <label class="label" for="vinInput">Vehicle identification number</label>
    <input id="vinInput" maxlength="24" value="${esc(code)}" placeholder="17 characters" autocomplete="off" autocapitalize="characters" spellcheck="false">
    <p id="vinMessage" class="foot ${missing?'err':''}">${missing?'No valid VIN barcode found. Try again closer or type it here.':''}</p>
    <p class="foot">Lookup sends a partial VIN to NHTSA. The serial number stays on your device. Internet required.</p>
    ${actions(btn('scanVin','Scan barcode','dark','barcode'),btn('goVin','Look up','light'))}`);
  act('scanVin',()=>{
    if(record&&record.source==='Photo'){
      pending=record;record=null;$('result').hidden=true;$('result').innerHTML='';$('scanner').hidden=false;
      hideSheet();mode(true);toast('Scan its barcode or tap Vehicle to go back');
    }else if(pending){hideSheet();mode(true);}
    else{reset();mode(true);}
  });
  act('goVin',()=>{
    const v=$('vinInput').value.trim().toUpperCase().replace(/[\s-]/g,'');
    if(v.length!==17){$('vinMessage').textContent='Enter 17 characters.';$('vinMessage').classList.add('err');return;}
    showBusy('Checking NHTSA');Native.lookup(v,++request);
  });
  $('vinInput').onkeydown=e=>{if(e.key==='Enter')$('goVin').click();};
}
function pricing(c){
  let q={value:'Unavailable',single:null,results:[],available:Native.available(),note:'Too few listings for this vehicle. Check the model or choose another year.'};
  if(!q.available){q.note='Opening the U.S. price guide…';return q;}
  let years=c.year?[c.year]:list('year',c.make,c.model).filter(x=>x>=c.start&&x<=c.end);
  q.results=years.map(y=>parse(Native.value(c.make,c.model,y,c.miles,c.trim||''))).filter(Boolean);
  if(!q.results.length)return q;
  if(q.results.length===1){
    const s=q.single=q.results[0];q.value=money(s.mid);q.note=(c.year?'':s.year+' only · ')+s.note;
    if(c.trim&&!s.trim)q.note='All trims · '+q.note;
  }else{
    const mids=q.results.map(r=>r.mid),a=Math.min(...mids),b=Math.max(...mids);
    q.value=a===b?money(a):money(a)+' – '+money(b);
    const ys=q.results.map(r=>r.year);
    q.note='Yearly medians for '+ys.length+' model years ('+since(Math.min(...ys),Math.max(...ys))+'). Choose a year to refine.';
  }
  return q;
}
function line(k,v,cls=''){return `<div class="line ${cls}"><span>${esc(k)}</span><b>${esc(v)}</b></div>`;}
function band(label,value,frac){return `<div class="band"><span>${esc(label)}</span><span>${esc(value)}</span></div><div class="graph"><i style="width:${Math.max(1,Math.min(99,frac*100))}%"></i></div>`;}
const matchScore=c=>Math.min(99,Math.max(1,Math.round(c.score*100)))+'%';
function render(){
  let c=record;if(!c)return;
  let q=pricing(c),s=q.single,era=c.year||since(c.start,c.end),uncertain=c.uncertain&&c.source==='Photo';
  let lines='',note='',ref='Refine value';
  const yr=(!c.year&&s)?s.year+' median':'Median ask';
  if(page===0){
    lines=line(c.year?'Model year':'Approx. years',era);
    if(c.source==='Photo')lines+=line('Photo match',matchScore(c)+(uncertain?' · Verify':''),uncertain?'warn':'');
    else lines+=line('Identified by',c.source==='VIN'?'NHTSA VIN':'Manual entry');
    lines+=line('Price trim',c.trim||'All trims')+line('Mileage',c.miles<0?'All mileages':num(c.miles)+' mi');
    lines+=line(s?yr:'Asking range',q.value,'price');
    note=(uncertain?'Check this match. ':'')+'U.S. listings · Oct 2026 · '+q.note;
    if(!q.results.length)ref='Look up value';
  }else if(page===1){
    if(s){
      lines=band('Lower quartile',money(s.low),s.low/(s.high*1.12))+band('Median ask',money(s.mid),s.mid/(s.high*1.12))+band('Upper quartile',money(s.high),1/1.12);
      lines+=line('Price basis',s.year+' '+s.make+' '+s.model)+line('Trim',s.trim||'All trims');
      note=q.note+'. U.S. asking prices, Oct 2026. The quartiles enclose the middle half of listings.';
    }else if(q.results.length){
      const peak=Math.max(...q.results.map(x=>x.mid));
      lines=q.results.map(r=>band(r.year+' · '+num(r.count)+' listings',money(r.mid),r.mid/(peak*1.07))).join('');
      note='U.S. median asking prices by model year · Oct 2026. '+q.note;
    }else{lines=line('Estimate','Unavailable');note=q.note;ref='Look up value';}
  }else{
    if(c.source==='Photo'){
      lines=line('Generation',c.generation||since(c.start,c.end))+line('Production era',since(c.start,c.end))+line('Catalog rarity',(c.rarity||'').replace(/_/g,' '),'pink');
      lines+=line('Recognition','On device');
      note='Photo matches are suggestions. Rarity comes from the model catalog. Confirm the year and trim with a VIN.';
    }else if(c.source==='VIN'){
      for(let pair of [['Factory trim',c.factoryTrim],['Body',c.body],['Engine',c.engine],['Drive',c.drive],['Transmission',c.transmission],['Fuel',c.fuel],['Assembly',c.country]])if(pair[1])lines+=line(...pair);
      if(!lines)lines=line('Year',era)+line('Trim',c.factoryTrim||'Unknown');
      note='Reported by NHTSA vPIC from the VIN descriptor. Some equipment may vary.';
    }else{
      lines=line('Year',era)+line('Trim',c.trim||'All trims')+line('Source','Manual entry');
      note='Use a VIN to check factory details, or scan a vehicle to see its generation.';
    }
    ref='Check VIN';
  }
  let tabs=['Overview','Value','Details'].map((s,i)=>`<button class="${i===page?'active':''}" id="tab${i}">${s}</button>`).join('');
  const saved=!!c.saved&&!changed;
  $('result').innerHTML=`<div id="scene">${photo?'<img src="'+esc(photo)+'" alt="Scanned vehicle">':ico('car')}</div>
    <button id="backCam">${ico('left')}${isSavedView?'Collection':'Back'}</button>
    <div id="screen"><div id="tabs">${tabs}</div>
      <div id="card"><div id="cardtop">${ico('optic','ghost')}
        <div><small>${esc(c.make)}</small><h2>${esc(c.model)}</h2></div>
        <button id="identity" aria-label="Edit vehicle">${ico('edit')}</button></div>
      <div id="lines">${lines}</div></div>
      <div id="fine">${esc(note)}</div>
      ${actions(btn('refine',ref,'dark',page===2?'barcode':'edit'),btn('saveCar',saved?'Saved':c.saved?'Update':'Save car','light',saved?'tick':'save'))}
      ${isSavedView?'<button id="deleteCar" class="textbtn pink">Remove from collection</button>':''}
    </div>`;
  const img=$('scene').querySelector('img');
  if(img){
    const fit=()=>{
      if(!img.isConnected||!img.naturalHeight)return;
      const scene=$('scene'), ratio=img.naturalWidth/img.naturalHeight;
      scene.classList.toggle('portrait',ratio>1.12*scene.clientWidth/scene.clientHeight);
      scene.style.setProperty('--image','url("'+img.src+'")');
    };
    img.onload=fit; if(img.complete)fit();
  }
  act('backCam',window.back);
  for(let i=0;i<3;i++)act('tab'+i,()=>{page=i;render();});
  act('refine',()=>page===2?vinEntry(''):editor(false));
  act('identity',()=>c.source==='Photo'?alternatives():editor(true,true));
  act('saveCar',()=>{
    if(saved){toast('Already in your collection');return;}
    let id=Native.save(JSON.stringify(c),!!photo);
    if(!id){toast('Couldn’t save. Check device storage.');return;}
    c.saved=id;c.hasPhoto=!!photo;changed=false;render();toast('Saved to collection');
  });
  act('deleteCar',()=>removeCar(c));
  let x0,y0;
  $('card').ontouchstart=e=>{x0=e.touches[0].clientX;y0=e.touches[0].clientY;};
  $('card').ontouchend=e=>{
    let dx=e.changedTouches[0].clientX-x0,dy=e.changedTouches[0].clientY-y0;
    if(Math.abs(dx)>55&&Math.abs(dx)>Math.abs(dy)*1.5){page=(page+(dx>0?2:1))%3;render();}
  };
}

function options(rows,selected,title){
  return (title?`<option value="">${esc(title)}</option>`:'')+rows.map(r=>`<option value="${esc(r)}" ${isMatch(r,selected)?'selected':''}>${esc(r)}</option>`).join('');
}
function editor(full,keep=false){
  if(!Native.available()){toast('Opening the price guide. Try again in a moment.');return;}
  let c=record||{},initial=pricingSeed(c);
  let editMake=full||!initial, allowSame=c.source==='Photo'&&!editMake;
  if(!keep&&!record){photo='';fromShot=0;}
  const selector=(field,label)=>`<label class="label" for="${field}">${label}</label><select id="${field}"></select>`;
  sheet('edit',editMake?'Vehicle lookup':'Refine value',
    (editMake?`${selector('make','Make')}${selector('model','Model')}`:
    `<p>${esc(c.make+' '+c.model)}${c.start?' · '+since(c.start,c.end):''}</p>`)+
    `<div class="lane"><div>${selector('year','Model year')}</div><div>
    <label class="label" for="miles">Mileage (mi)</label><input type="text" id="miles" value="${c.miles>=0?c.miles:''}" inputmode="numeric" placeholder="Optional" maxlength="9"></div></div>${selector('trim','Trim')}
    <p class="foot" id="editNote">Only years with enough U.S. listings are shown. Leave mileage blank to include all mileages.</p>
    ${actions(btn('change','Change car','dark'),btn('apply','Get value','light'))}`);
  let oldMake=initial?initial.make:c.make||'',oldModel=initial?initial.model:c.model||'';
  let all=()=>editMake?[$('make').value,$('model').value]:[c.make,c.model];
  function trims(preselect){
    const [m,v]=all(),year=+$('year').value;
    const trims=year?list('trim',m,v,year):[];
    $('trim').innerHTML=options(trims,preselect?c.trim||c.factoryTrim:'','All trims');
    $('trim').disabled=!trims.length;$('apply').disabled=!year;
  }
  function years(preselect){
    const [m,v]=all();
    let ys=list('year',m,v);
    if(allowSame)ys=ys.filter(y=>y<=c.end&&y>=c.start);
    if(!editMake&&c.source==='VIN')ys=ys.filter(y=>y===c.year);
    $('year').innerHTML=options(ys,preselect?c.year:'',ys.length?'Choose year':'No years');
    if(ys.length===1)$('year').value=ys[0];
    $('year').disabled=!ys.length||(!editMake&&c.source==='VIN');trims(preselect);
  }
  function models(preselect){
    let a=list('model',$('make').value);
    $('model').innerHTML=options(a,preselect?oldModel:'','Choose model');
    $('model').disabled=!a.length;years(preselect);
  }
  if(editMake){
    $('make').innerHTML=options(list('make'),oldMake,'Choose make');models(true);
    $('make').onchange=()=>models(false);$('model').onchange=()=>years(false);
    $('change').textContent='Cancel';act('change',hideSheet);
    if(c.make&&!initial)$('editNote').textContent='There is no matching price sample for this vehicle. Select a listed model and year to compare.';
  }else{
    years(true);act('change',()=>editor(true,true));
    if(c.source==='VIN')$('editNote').textContent='Year from NHTSA. Choose Change car to compare another model year.';
  }
  $('year').onchange=()=>trims(false);
  act('apply',()=>{
    const [make,model]=all(),year=+$('year').value,trim=$('trim').value;
    let raw=$('miles').value.replace(/[\s,]/g,'');
    if(raw&&(!/^\d{1,6}$/.test(raw))){$('editNote').textContent='Enter a mileage from 0 to 999,999.';$('editNote').classList.add('err');return;}
    if(!year||!make||!model)return;
    let miles=raw?Number(raw):-1;
    let same=(!editMake||(initial&&isMatch(make,oldMake)&&isMatch(model,oldModel)&&(!c.start||year>=c.start&&year<=c.end)))&&!(c.source==='VIN'&&year!==c.year);
    let updated=same?Object.assign({},c,{year,miles,trim}):{make,model,year,miles,trim,source:'Manual'};
    if(c.saved){updated.saved=c.saved;updated.hasPhoto=c.hasPhoto;changed=true;}
    if(!keep&&!record)photo='';
    showResult(updated);
  });
}
function pricingSeed(c){
  if(!c.make)return null;
  return pricing(c).results[0]||null;
}
function alternatives(){
  let c=record;
  sheet('alt','Photo matches',`<p>Scores reflect the model’s best guesses. Check the badge and body style before choosing one.</p>
  <div class="choices">${c.matches.map((m,i)=>`<button id="pick${i}"><span><strong>${esc(m.make+' '+m.model)}</strong><small>${since(m.start,m.end)} ${esc(m.generation)}</small></span><span class="${i===c.choice?'cyan':''}">${matchScore(m)}</span></button>`).join('')}</div>
  ${actions(btn('type','Enter car'),btn('check','Check VIN','light','barcode'))}`);
  c.matches.forEach((m,i)=>act('pick'+i,()=>i===c.choice?hideSheet():chooseMatch(c.matches,i,true)));
  act('type',()=>editor(true,true));act('check',()=>vinEntry(''));
}
function collection(){
  if(pending){restorePhoto();return;}
  const entries=parse(Native.collection());
  let html=entries.length?`<div id="entries"></div>`:`<p>Save a scan or a manual lookup to keep it here. Your collection stays on this device.</p>${btn('done','Return to scanner','light wide')}`;
  sheet('collection','Collection · '+entries.length,html);
  if(!entries.length){act('done',hideSheet);return;}
  $('entries').innerHTML=entries.map((c,i)=>`<button class="savedrow" id="open${i}">
  ${c.hasPhoto?`<img loading="lazy" src="${esc(c.saved)}.jpg" alt="">`:`<span class="thumb">${ico('car')}</span>`}
  <div><strong>${esc(c.make+' '+c.model)}</strong><small>${esc(c.year||since(c.start,c.end))} · ${esc(c.source)}</small></div>${ico('next')}</button>`).join('');
  entries.forEach((c,i)=>act('open'+i,()=>{isSavedView=true;changed=false;photo=c.hasPhoto?c.saved+'.jpg':'';showResult(c);}));
}
function removeCar(c){
  sheet('remove','Remove from collection?',`<p>This deletes the saved ${esc(c.make+' '+c.model)}${c.hasPhoto?' and its photo':''} from this device.</p>${actions(btn('keep','Keep'),btn('remove','Remove','danger'))}`);
  act('keep',hideSheet);act('remove',()=>{if(Native.remove(c.saved)){reset();collection();}else toast('Couldn’t remove this entry');});
}
function help(){
  sheet('help','WAiNK · 1.0',
  `<p>Center one car and hold the viewfinder or the aperture button until the ring fills. A pink marker follows a detected vehicle. For a better match, show a whole front or rear corner.</p>
  <h3>Check a match</h3><p>Tap the pencil beside the model for alternatives. The offline catalog covers 896 vehicle categories across 76 makes. Production periods can differ from U.S. model years. A high score can still be wrong.</p>
  <h3>VIN &amp; photos</h3><p>Use VIN for a U.S. door-label barcode or type the 17 characters. The app checks the VIN locally and asks before sending a partial VIN to NHTSA. Scans and photos stay on this device. Only saved entries persist in your collection.</p>
  <h3>Price guide</h3><p>Swipe a result to compare asking prices. Refine by year, trim and mileage. The guide does not account for condition, title history or local demand.</p>
  <details><summary>Price data and method</summary><pre>${esc(Native.credits())}</pre></details>
  <h3>Personal use</h3>
  <p>Independent fan project. No affiliation with Rockstar Games. The AutoVision model is licensed for noncommercial use. Commercial use requires a separate license.</p>
  <p class="foot">Required Notice: Copyright (c) 2026 AutoVision / Bogdan Moldovan<br>AutoVision v5.13.0 · github.com/bmoldo/carvision<br>PolyForm Noncommercial 1.0.0</p>
  <p class="foot">EfficientDet-Lite0 from TensorFlow, Google LiteRT 1.4.1 and ZXing 3.5.3 use Apache 2.0. Barlow Condensed uses SIL OFL 1.1. Vehicle descriptors provided by NHTSA vPIC.</p>`+
  ['AutoVision','LiteRT','Apache-2.0','Barlow'].map(n=>`<details data-license="${n}"><summary>${n} license</summary><pre></pre></details>`).join(''));
  document.querySelectorAll('[data-license]').forEach(el=>el.ontoggle=async()=>{
    let pre=el.querySelector('pre');if(!el.open||pre.textContent)return;
    let rsp=await fetch('legal/'+el.dataset.license+'.txt');pre.textContent=await rsp.text();
  });
}
Native.ready();
mode(false);
window.addEventListener('resize',()=>{
  const img=document.querySelector('#scene img');if(img&&img.onload)img.onload();
});
