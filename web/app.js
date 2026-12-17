'use strict';
const $ = selector => document.querySelector(selector);
const all = selector => [...document.querySelectorAll(selector)];
const clamp = x => Math.min(1, Math.max(0, x));
const reduce = matchMedia('(prefers-reduced-motion: reduce)');
const narrow = matchMedia('(max-width:900px)');
const pointer = matchMedia('(hover:hover) and (pointer:fine)');
const mark = (list, index) => list.forEach((item,i)=>item.setAttribute('aria-pressed',i===index));

function menu(open) {
  $('#menu').setAttribute('aria-expanded',open);
  $('nav').classList.toggle('open',open);
}
$('#menu').onclick=()=>menu(!$('nav').classList.contains('open'));
document.addEventListener('click',e=>{if(!e.target.closest('#menu')) menu(false)});
$('#menu').addEventListener('keydown',e=>{
  if(e.key==='Tab'&&!e.shiftKey&&$('nav').classList.contains('open')){
    e.preventDefault();$('nav a').focus();
  }
});
$('header').addEventListener('focusout',e=>{if(!e.currentTarget.contains(e.relatedTarget))menu(false)});
document.addEventListener('keydown',e=>{
  if(e.key==='Escape' && $('nav').classList.contains('open')) {menu(false);$('#menu').focus()}
});
narrow.onchange=()=>{menu(false);draw()};
const popup=$('dialog');
function openInfo(which) {
  const photos=which==='photos';
  $('#dialog-title').textContent=photos?'사진 출처':'설치 안내';
  $('.platforms').hidden=photos;
  mark(all('.platforms button'),which==='apple'?1:0);
  all('dialog section').forEach(section=>section.hidden=section.id!==which);
  if(!popup.open) popup.showModal();
}
all('[data-install]').forEach(b=>b.onclick=()=>openInfo(b.dataset.install==='apple'?'apple':'android'));
$('[data-info]').onclick=()=>openInfo('photos');
popup.onclick=e=>{
  if(e.target!==popup)return;
  const r=popup.getBoundingClientRect();
  if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom)popup.close();
};

function tick() {
  const now=new Date();
  $('time').textContent=now.toLocaleTimeString('ko-KR',{hour:'2-digit',minute:'2-digit',hourCycle:'h23'});
  $('.clock span').textContent=now.toLocaleDateString('ko-KR',{month:'long',day:'numeric',weekday:'long'});
}
tick();setInterval(tick,10000);

const choices=all('.choices button'), dots=all('.photos button');
const screens=['','night.png','dashboard.png','mac-dashboard.png'];
const photos=['sunset.jpg','sample_lake.webp','sample_kitten.webp','sample_stars.webp'];
const art=$('.art');
let mode=0,photo=0,request=0,pendingPhoto=0;
async function show(index,which=photo){
  const id=++request;
  pendingPhoto=which;
  const status=$('#screen-status');
  status.textContent='';
  const loading=setTimeout(()=>{if(id===request)status.textContent='화면을 불러오고 있어요.'},350);
  const img=new Image();
  img.src=!index && which===0 && localPhoto ? localPhoto : 'assets/'+(index?screens[index]:photos[which]);
  img.alt=index?choices[index].textContent+' 화면 예시':dots[which].ariaLabel+' 사진';
  try{await img.decode()}catch{
    if(id===request){
      pendingPhoto=photo;
      status.textContent='화면을 불러오지 못했어요. 다시 선택해 주세요.';
    }
    return;
  }finally{clearTimeout(loading)}
  if(id!==request)return;
  $('#screen-status').textContent='';
  mode=index;photo=which;art.setAttribute("aria-label",img.alt);
  $('.display').classList.toggle('sample',mode!==0);
  mark(choices,mode);mark(dots,photo);
  $('.photos').hidden=mode!==0;
  $('#clock-switch').hidden=mode!==0;
  $('.clock').hidden=mode!==0||!clockOn;
  art.classList.toggle('fit',!index&&!which&&fit);
  img.alt='';
  const previous=art.lastElementChild;
  previous?.getAnimations().forEach(animation=>animation.finish());
  art.replaceChildren(...(previous?[previous]:[]),img);
  if(!reduce.matches) await img.animate([{opacity:0},{opacity:1}],{duration:190,easing:'cubic-bezier(.23,1,.32,1)'}).finished;
  previous?.remove();
}
choices.forEach((btn,i)=>{
  btn.setAttribute('aria-controls','frame');
  btn.nextElementSibling.id='description-'+i;
  btn.setAttribute('aria-describedby',btn.nextElementSibling.id);
});
choices.forEach((btn,i)=>btn.onclick=()=>{
  const area=$('#explore');
  if(!narrow.matches && area.getBoundingClientRect().top>innerHeight*.22){
    area.scrollIntoView({block:'start'});
  }
  manual=true;show(i);
});
dots.forEach((btn,i)=>btn.onclick=()=>{manual=true;show(0,i)});
// Keep vertical scrolling and zoom native. A horizontal swipe changes one photo.
const frameView=$('#frame');
let swipe=null;
function stepPhoto(direction,focus=false){
  const next=(pendingPhoto+direction+photos.length)%photos.length;
  if(focus)dots[next].focus({preventScroll:true});
  manual=true;show(0,next);
}
$('.photos').onkeydown=e=>{
  if(e.key!=='ArrowRight'&&e.key!=='ArrowLeft')return;
  e.preventDefault();
  stepPhoto(e.key==='ArrowRight'?1:-1,true);
};
frameView.onpointerdown=e=>{
  if(zoomed||e.button!==0||!e.isPrimary||e.target.closest('button'))return;
  swipe={id:e.pointerId,x:e.clientX,y:e.clientY};
  frameView.setPointerCapture(e.pointerId);
};
frameView.onlostpointercapture=()=>{swipe=null};
frameView.onpointerup=e=>{
  if(!swipe||e.pointerId!==swipe.id)return;
  const dx=e.clientX-swipe.x,dy=e.clientY-swipe.y;
  swipe=null;
  if(Math.abs(dx)>=36 && Math.abs(dx)>Math.abs(dy)*1.5)navigate(dx<0?1:-1);
};
const tablet=$('.tablet'), tour=$('.tour'), rail=$('.rail'), stage=$('.stage');
// Each strip is a chord. Match the light at both ends to its neighbours.
const segments=16;
const halfStep=Math.PI/(4*segments);
const near='var(--radius)', far='calc(100% - var(--radius))';
tablet.style.setProperty('--chord',2*Math.sin(halfStep));
tablet.style.setProperty('--offset',Math.cos(halfStep));
const shade=a=>'rgba(20,15,12,'+(.19+.16*Math.sin(a)+.06*Math.cos(a))+')';
[[far,far],[near,far],[near,near],[far,near]].forEach(([left,top],quarter)=>{
  for(let i=0;i<segments;i++){
    const angle=(quarter*segments+i)*2*halfStep;
    const strip=document.createElement('div');
    strip.className='corner';
    Object.assign(strip.style,{left,top});
    strip.style.setProperty('--angle',(angle+halfStep)+'rad');
    strip.style.setProperty('--start',shade(angle));
    strip.style.setProperty('--end',shade(angle+2*halfStep));
    tablet.append(strip);
  }
});

let x=0,y=0,tx=0,ty=0,frame=0,visible=true;
const measureRoom=()=>{
  if(narrow.matches){
    const surface=$('.intro').offsetHeight+stage.offsetHeight-24;
    tour.style.setProperty('--room-height',Math.round(surface/.878)+'px');
  }else tour.style.removeProperty('--room-height');
  draw();
};
const resize=new ResizeObserver(measureRoom);
resize.observe($('.intro'));resize.observe(stage);
function draw(){
  if(!frame&&visible)frame=requestAnimationFrame(position);
}
function position(){
  frame=0;
  const top=tour.getBoundingClientRect().top;
  const mobile=narrow.matches;
  const end=mobile?$('.intro').offsetHeight:tour.offsetHeight-stage.offsetHeight;
  const progress=clamp(-top/Math.max(1,end));
  const chapter=progress<.43?0:progress<.66?1:2;
  if(!manual&&!viewer.open&&chapter!==lastChapter){
    lastChapter=chapter;
    show(chapter);
  }
  const fade=mobile?clamp((progress-.15)/.82):clamp(progress*1.25);
  tour.style.setProperty('--progress',fade);
  if(mobile||reduce.matches){
    $('.face').inert=false;
    tablet.style.setProperty('--rx','0deg');tablet.style.setProperty('--ry','0deg');
    stage.style.setProperty('--shadow','1.1');return;
  }
  x+=(tx-x)*.11;y+=(ty-y)*.11;
  const t=clamp((progress-.07)/.62);
  const turn=t*t*(3-2*t);
  stage.style.setProperty('--glint',(35+x*28+turn*30)+'%');
  const yaw=-9-351*turn+x*3;
  $('.face').inert=turn>.21 && turn<.76;
  tablet.style.setProperty('--ry',yaw+'deg');
  tablet.style.setProperty('--rx',(-5+5*turn-y*2)+'deg');
  stage.style.setProperty('--shadow',.16+1.04*Math.abs(Math.cos(yaw*Math.PI/180)));
  if(Math.abs(tx-x)+Math.abs(ty-y)>.005)draw();
}
tour.addEventListener('pointermove',e=>{
  if(!pointer.matches||narrow.matches||reduce.matches)return;
  const control=swipe||e.target.closest('button,a');
  tx=control?0:e.clientX/innerWidth*2-1;
  ty=control?0:e.clientY/innerHeight*2-1;
  draw();
});
tour.onpointerleave=()=>{tx=ty=0;draw()};
addEventListener('scroll',draw,{passive:true});
addEventListener('resize',draw);
reduce.onchange=draw;
new IntersectionObserver(([entry])=>{visible=entry.isIntersecting;if(visible)draw()}).observe(tour);
draw();

let manual=false,lastChapter=0,localPhoto='',fit=false,clockOn=true,zoomed=false;
const viewer=$('#viewer'), box=$('.enlarged'), home=$('.face');
const file=$('#file'), notice=$('.availability'), initial=notice.textContent;
const pressed=(selector,value)=>$(selector).setAttribute('aria-pressed',value);
let selection=0;
$('#upload').onclick=()=>file.click();
file.onchange=async()=>{
  const f=file.files[0];
  if(!f)return;
  file.value='';
  const version=++selection;
  if(!['image/jpeg','image/png','image/webp'].includes(f.type)||f.size>20*1024*1024){
    notice.textContent='20MB 이하의 JPG, PNG, WebP 사진을 선택하세요.';return;
  }
  const url=URL.createObjectURL(f), test=new Image();
  test.src=url;
  try{await test.decode()}catch{
    URL.revokeObjectURL(url);
    if(version===selection)notice.textContent='사진을 열 수 없어요. 다른 파일을 선택하세요.';
    return;
  }
  if(version!==selection){URL.revokeObjectURL(url);return}
  if(localPhoto)URL.revokeObjectURL(localPhoto);
  localPhoto=url;
  manual=true;
  dots[0].ariaLabel='내';
  $('#editing').hidden=false;
  notice.textContent='내 사진을 적용했어요. 사진은 서버에 전송되지 않습니다.';
  show(0,0);
};
$('#reset').onclick=()=>{
  selection++;
  URL.revokeObjectURL(localPhoto);
  localPhoto='';fit=false;pressed('#fit',false);
  dots[0].ariaLabel='노을';
  $('#editing').hidden=true;notice.textContent=initial;
  $('#upload').focus({preventScroll:true});show(0,0);
};
$('#fit').onclick=()=>{fit=!fit;pressed('#fit',fit);show(0,0)};
$('#clock-switch').onclick=()=>{
  clockOn=!clockOn;pressed('#clock-switch',clockOn);
  $('.clock').hidden=!clockOn;
};

const lights=all('.lighting button');
let lightChoice=0,light=-1;
function illuminate(){
  const hour=new Date().getHours();
  const value=lightChoice||(hour<6?4:hour<11?1:hour<17?2:hour<20?3:4);
  if(value===light)return;
  light=value;tour.dataset.light=value;
  lights[0].ariaLabel='자동 조명 · '+lights[value].textContent;
}
lights.forEach((b,i)=>b.onclick=()=>{
  lightChoice=i;mark(lights,i);illuminate();
  if(!localPhoto){manual=true;show(0,lightChoice?[0,1,2,0,3][light]:0)}
});
mark(lights,0);illuminate();setInterval(illuminate,60000);

const monitors=all('#mac .options button'), monitor=$('#monitor img');
const macFiles=['mac-dashboard','mac-full-live','mac-clock'];
let macIndex=0,macView=false;
const pads=all('#remote .remote-copy button'),padImage=$('#pad-preview img');
const padFiles=['pad62','keyboard62','hybrid62','numbers62'];
const padHints=[$('#pad-hint').textContent,
  'Mac의 입력 언어와 Caps Lock 상태를 확인하며 한글과 영문을 입력해요.',
  '트랙패드 옆에 자주 쓰는 단축키를 두고 화면 분할 비율을 조절해요.',
  '숫자와 연산자를 모아 둔 키패드로 스프레드시트에 값을 입력해요.'];
let padIndex=0;
function switchPad(i){
  padIndex=i;mark(pads,i);
  padImage.src='assets/'+padFiles[i]+'.png';
  padImage.alt='Mac '+pads[i].textContent;
  $('#pad-hint').textContent=padHints[i];
  if(macView==='pad')box.replaceChildren(padImage.cloneNode());
}
pads.forEach((b,i)=>b.onclick=()=>switchPad(i));
$('#pad-preview').onclick=()=>openView('pad');

const routes=all('#routing .options button'),cable=$('#cable');
let plugged=true,routeMode=0;
function updateRoute(){
  const usb=plugged && routeMode!==2;
  const offline=!plugged && routeMode===1;
  const path=$('.route-path');
  path.dataset.route=usb?'usb':offline?'offline':'wifi';
  $('.route-path b').textContent=usb?'USB':offline?'연결 끊김':'Wi-Fi';
  $('#routing [role=status]').textContent=usb?'USB로 연결 중입니다.':
    offline?'USB 전용에서는 케이블을 다시 꽂아야 합니다.':
    routeMode===2?'Wi-Fi 전용에서는 케이블과 관계없이 Wi-Fi를 사용합니다.':
    'Wi-Fi로 전환했습니다. 케이블을 꽂으면 USB로 돌아갑니다.';
  cable.textContent=plugged?'USB 케이블 빼기':'USB 케이블 꽂기';
  mark(routes,routeMode);
}
routes.forEach((b,i)=>b.onclick=()=>{routeMode=i;updateRoute()});
cable.onclick=()=>{plugged=!plugged;updateRoute()};
function switchMac(i){
  macIndex=i;mark(monitors,i);
  monitor.src='assets/'+macFiles[i]+'.png';monitor.alt=monitors[i].textContent;
  if(macView)box.replaceChildren(monitor.cloneNode());
  else if(!reduce.matches)monitor.animate([{opacity:.35},{opacity:1}],{duration:250});
}
monitors.forEach((b,i)=>b.onclick=()=>switchMac(i));
function scaleView(active){
  zoomed=active;pressed('#scale',active);
  $('#scale use').setAttribute('href',active?'#i-minus':'#i-plus');
  $('#scale span').textContent=active?'원래 크기':'2배 확대';
  box.classList.toggle('large',active);
  const canvas=$('.canvas');
  canvas.scrollLeft=(canvas.scrollWidth-canvas.clientWidth)/2;
  canvas.scrollTop=(canvas.scrollHeight-canvas.clientHeight)/2;
}
function openView(mac){
  const source=document.activeElement;
  macView=mac;
  box.replaceChildren(mac?(mac==='pad'?padImage:monitor).cloneNode():frameView);
  $('#zoom').hidden=true;
  viewer.returnValue=source===$('#zoom')?'zoom':'';
  viewer.showModal();scaleView(false);$('#exit').focus();
}
function navigate(direction){
  if(macView==='pad')switchPad((padIndex+direction+pads.length)%pads.length);
  else if(macView)switchMac((macIndex+direction+3)%3);
  else if(!mode)stepPhoto(direction);
  else{manual=true;show(1+(mode-1+direction+3)%3)}
}
$('#monitor').onclick=()=>openView(true);
$('#zoom').onclick=$('#expand').onclick=()=>openView(false);
$('#scale').onclick=()=>scaleView(!zoomed);
$('#exit').onclick=()=>viewer.close();
$('#prev').onclick=()=>navigate(-1);
$('#next').onclick=()=>navigate(1);
viewer.onkeydown=e=>{
  if(e.defaultPrevented)return;
  if(['ArrowLeft','ArrowRight'].includes(e.key)){
    e.preventDefault();navigate(e.key==='ArrowRight'?1:-1);
  }
};
viewer.onclose=()=>{
  scaleView(false);
  if(!macView)home.append(frameView);
  box.replaceChildren();$('#zoom').hidden=false;
  if(!macView&&viewer.returnValue==='zoom')$('#zoom').focus({preventScroll:true});
  macView=false;draw();
};
let startX;
box.addEventListener('touchstart',e=>{
  startX=macView&&!zoomed&&e.touches.length===1?e.touches[0].clientX:null;
},{passive:true});
box.addEventListener('touchend',e=>{
  if(startX==null)return;
  const delta=e.changedTouches[0].clientX-startX;
  if(Math.abs(delta)>40)navigate(delta<0?1:-1);
  startX=null;
});
const sleeves=all('#covers .options button');
sleeves.forEach((b,i)=>b.onclick=()=>{
  mark(sleeves,i);
  const cover=$('.album img');
  cover.src=b.querySelector('img').src;
  cover.alt=b.textContent;
  $('#covers').style.setProperty('--cover','url("'+cover.src+'")');
  if(!reduce.matches)cover.animate([{transform:'translateX(-4%)',opacity:.6},{transform:'none',opacity:1}],{duration:320});
});
$('#vinyl').onclick=()=>pressed('#vinyl',!$('.album').classList.toggle('plain'));
