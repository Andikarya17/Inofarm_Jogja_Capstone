// Runtime tiruan .dc.html untuk uji lokal (bukan runtime asli Claude Design)
(function(){
window.DCLogic=class{constructor(p){this.props=p||{};this.state={};}
setState(p,cb){if(typeof p==='function')p=p(this.state,this.props);this.state=Object.assign({},this.state,p||{});sched();if(cb)setTimeout(cb,0);}
forceUpdate(){sched();}};
let inst,tmpl,root,pending=false,errs=window.__dcErrors=[];
function sched(){if(pending)return;pending=true;Promise.resolve().then(()=>{pending=false;render();});}
function lit(p){p=p.trim();if(p==='true')return[true,1];if(p==='false')return[false,1];if(p==='null')return[null,1];if(/^-?\d+(\.\d+)?$/.test(p))return[+p,1];if(/^(['"]).*\1$/.test(p))return[p.slice(1,-1),1];return[0,0];}
function look(p,sc){const l=lit(p);if(l[1])return l[0];let v=sc;for(const k of p.trim().split('.')){if(v==null){errs.push('lookup null: '+p);return undefined;}v=v[k];}if(v===undefined)errs.push('undefined: '+p);return v;}
const WHOLE=/^\s*\{\{\s*([^}]+?)\s*\}\}\s*$/,ANY=/\{\{\s*([^}]+?)\s*\}\}/g;
function interp(s,sc){return s.replace(ANY,(m,p)=>{const v=look(p,sc);return v==null||v===false?'':String(v);});}
const SVGNS='http://www.w3.org/2000/svg';
function build(nodes,sc,ns,out,key){nodes.forEach((n,i)=>{const k=key+'.'+i;
if(n.nodeType===3){out.push(document.createTextNode(interp(n.textContent,sc)));return;}
if(n.nodeType!==1)return;const tag=n.tagName.toLowerCase();
if(tag==='sc-if'){const m=WHOLE.exec(n.getAttribute('value')||'');const v=m?look(m[1],sc):false;if(v)build([...n.childNodes],sc,ns,out,k);return;}
if(tag==='sc-for'){const m=WHOLE.exec(n.getAttribute('list')||'');const L=m?look(m[1],sc):[];const as=n.getAttribute('as')||'item';if(!Array.isArray(L)){errs.push('sc-for not array: '+n.getAttribute('list'));return;}L.forEach((it,j)=>{const s2=Object.create(sc);s2[as]=it;s2.$index=j;build([...n.childNodes],s2,ns,out,k+'['+j+']');});return;}
const nns=tag==='svg'?SVGNS:ns;const el=nns?document.createElementNS(nns,tag==='lineargradient'?'linearGradient':tag):document.createElement(tag);
el.setAttribute('data-mk',k);
for(const a of [...n.attributes]){const nm=a.name,val=a.value;if(nm.startsWith('hint-'))continue;const m=WHOLE.exec(val);
if(m){const v=look(m[1],sc);if(nm.startsWith('on')){if(typeof v!=='function'){errs.push('handler not fn: '+nm+'='+val);continue;}let ev=nm.slice(2);if(ev==='change'){const t=(el.getAttribute&&n.getAttribute('type'))||'';ev=(tag==='select'||t==='checkbox'||t==='radio'||t==='date'||t==='time')?'change':'input';}el.addEventListener(ev,e=>{v(e);});continue;}
if(nm==='value'||nm==='checked'||nm==='disabled'||nm==='selected'){el.__p=el.__p||{};el.__p[nm]=v;if(nm!=='value'){if(v)el.setAttribute(nm,'');}continue;}
if(v==null||v===false)continue;el.setAttribute(nm==='classname'?'class':nm,String(v));}
else el.setAttribute(nm,interp(val,sc));}
const kids=[];build([...(tag==='template'?n.content.childNodes:n.childNodes)],sc,nns,kids,k);kids.forEach(c=>el.appendChild(c));
if(el.__p){for(const p in el.__p){if(p==='value')el.value=el.__p[p]==null?'':el.__p[p];else el[p]=!!el.__p[p];}}
out.push(el);});}
function render(){let vals;try{vals=inst.renderVals();}catch(e){errs.push('renderVals: '+e.stack);console.error(e);return;}
const ae=document.activeElement,ak=ae&&ae.getAttribute&&ae.getAttribute('data-mk'),ss=ae&&ae.selectionStart;
const scrolls={};root.querySelectorAll('[data-mk]').forEach(e=>{if(e.scrollTop)scrolls[e.getAttribute('data-mk')]=e.scrollTop;});
const out=[];build(tmpl,vals,null,out,'r');root.replaceChildren(...out);
for(const k in scrolls){const e=root.querySelector('[data-mk="'+CSS.escape(k)+'"]');if(e)e.scrollTop=scrolls[k];}
if(ak){const e=root.querySelector('[data-mk="'+CSS.escape(ak)+'"]');if(e){e.focus();try{if(ss!=null)e.setSelectionRange(ss,ss);}catch(x){}}}
if(inst.componentDidUpdate)inst.componentDidUpdate();}
window.dcBoot=async function(url,props){const txt=await (await fetch(url)).text();const doc=new DOMParser().parseFromString(txt,'text/html');
doc.querySelectorAll('head link[rel=stylesheet]').forEach(l=>{const k=l.cloneNode();k.setAttribute('href',l.getAttribute('href').replace(/^\//,''));document.head.appendChild(k);});
const x=doc.querySelector('x-dc');const hm=x.querySelector('helmet');if(hm){[...hm.children].filter(c=>!/fonts\.googleapis/.test(c.getAttribute('href')||'')).forEach(c=>document.head.appendChild(c.cloneNode(true)));hm.remove();}
tmpl=[...x.childNodes];const src=doc.querySelector('script[data-dc-script]').textContent;
const Cls=new Function('DCLogic',src+'\nreturn Component;')(window.DCLogic);inst=new Cls(props);inst.props=props;window.__inst=inst;
root=document.getElementById('root');render();if(inst.componentDidMount)inst.componentDidMount();};
})();
