package uz.kitobskaner.office

/**
 * Hujjat ko'rish dvigateli (WebView ichida, [EDITOR_JS] dan oldin yuklanadi).
 *
 * - Word turidagi hujjatlar: haqiqiy qog'oz sahifalari — bo'limlar (o'lcham, yo'nalish), kolontitullar, sahifa raqamlari,
 *   ustki va past izohlar, uzun xatboshi va jadvallarni sahifalar orasida bo'lish; mobil rejimda ekranga moslashgan oqim.
 * - Excel: "A4" rejimi — chop etiladigan betlar (qog'oz, hoshiya, masshtab, takrorlanuvchi qatorlar fayldan olinadi).
 * - Umumiy: mundarija, sahifaga o'tish, o'qilgan joy, mavzu (tungi, sepiya, yashil), matn o'lchami, ovozli o'qish uchun matn.
 *
 * Bo'lingan xatboshi/qatorlar faqat ko'rishda bo'ladi: tahrir boshlanishidan oldin asl holiga qaytariladi.
 */
const val VIEWER_JS = """
var QV=(function(){
var B=document.body,K=B.getAttribute('data-kind')||'',S={view:'desktop',editing:false,snap:false},PG=null,SEC=[],PX=4/3,fzk=1,nb=0,Z=1,XZ=1;
function each(l,f){for(var i=0;i<l.length;i++)f(l[i],i)}
function R(){return document.getElementById('doc')}
function deco(e){var c=e.classList;return c.contains('pgno')||c.contains('hf')||c.contains('fnt')}
function pagesOf(){var r=R();return r?Array.prototype.slice.call(r.querySelectorAll(':scope > .page')):[]}
function blocks(){var out=[];each(pagesOf(),function(p){each(Array.prototype.slice.call(p.children),function(c){if(deco(c))return;
 if(c.classList.contains('cols')&&c.hasAttribute('data-colw')){each(Array.prototype.slice.call(c.children),function(x){out.push(x)});c.remove()}else out.push(c)})});return out}
function brkOf(b){var br=b.getAttribute('data-brk');if(br)return br;var pb=b.querySelector&&b.querySelector('.pb');if(!pb)return null;
 var r=document.createRange();r.setStart(b,0);r.setEndBefore(pb);return r.toString().replace(/\s/g,'').length?'after':'before'}
function mkPage(){var p=document.createElement('div');p.className='page';if(S.editing)p.contentEditable='true';return p}
/* --- bo'linganlarni tiklash --- */
function unsplit(){var r=R();if(!r)return;
 each(r.querySelectorAll('[data-tc]'),function(w){var f=w._t;if(!f)return;var a=tblOf(f),t=tblOf(w);if(!a||!t)return;var bd=a.tBodies[0]||a;
  each(Array.prototype.slice.call(t.rows),function(x){if(!x.hasAttribute('data-rh'))bd.appendChild(x)});w.remove();unfix(f)});
 each(r.querySelectorAll('[data-cont]'),function(e){e.remove()});
 each(r.querySelectorAll('[data-cut]'),function(e){if(e._o)e.parentNode.replaceChild(e._o,e);else e.removeAttribute('data-cut')})}
function tblOf(w){return w.tagName=='TABLE'?w:w.querySelector(':scope > table')}
function unfix(w){var t=tblOf(w);if(!t||t._st===undefined)return;var c=t.querySelector(':scope > colgroup[data-q]');if(c)c.remove();if(t._st==null)t.removeAttribute('style');else t.setAttribute('style',t._st);t._st=undefined}
/* --- bo'lish --- */
function lines(b){var r=document.createRange();r.selectNodeContents(b);var q=r.getClientRects(),L=[];
 for(var i=0;i<q.length;i++){var c=q[i];if(c.height<1)continue;var l=L[L.length-1];if(l&&c.top<l.b-Math.min(c.height,l.b-l.t)*.4&&c.bottom>l.t+2){l.b=Math.max(l.b,c.bottom);l.t=Math.min(l.t,c.top)}else L.push({t:c.top,b:c.bottom})}return L}
function cutP(b,lim){if(b.tagName!='P'&&b.tagName!='DIV'&&b.tagName!='LI')return null;if(b.tagName=='DIV'&&!b.hasAttribute('data-txt'))return null;
 if(b.querySelector('img,table,svg,.pb,.tbx,iframe'))return null;var L=lines(b),n=L.length,k=0;while(k<n&&L[k].b<=lim+.5)k++;if(k>=n)return null;if(n-k<2)k=n-2;if(k<2)return null;
 var w=document.createTreeWalker(b,NodeFilter.SHOW_TEXT),T=[],N=0,t;while(t=w.nextNode()){if(t.parentElement.closest('.bul'))continue;T.push([t,N]);N+=t.data.length}
 function loc(o){var a=0,z=T.length-1;while(a<z){var m=(a+z+1)>>1;if(T[m][1]<=o)a=m;else z=m-1}return[T[a][0],o-T[a][1]]}
 var rg=document.createRange();function topAt(o){for(var j=o;j<N&&j<o+40;j++){var p=loc(j);rg.setStart(p[0],p[1]);rg.setEnd(p[0],p[1]+1);var q=rg.getClientRects();if(q.length&&q[0].height>0)return (q[0].top+q[0].bottom)/2}return 1e9}
 var lo=0,hi=N,y=L[k].t;while(lo<hi){var m=(lo+hi)>>1;if(topAt(m)>y)hi=m;else lo=m+1}if(lo<=0||lo>=N)return null;
 var o=b._o||(b.hasAttribute('data-cont')?null:b.cloneNode(true)),at=loc(lo),rest=b.cloneNode(false);rg.setStart(at[0],at[1]);rg.setEndAfter(b.lastChild);rest.appendChild(rg.extractContents());
 rest.setAttribute('data-cont','1');rest.removeAttribute('data-cut');rest.removeAttribute('data-bm');rest.style.textIndent='0';rest.style.marginTop='0';if(o){b._o=o;b.setAttribute('data-cut','1')}
 b.style.marginBottom='0';if(getComputedStyle(b).textAlign=='justify')b.style.textAlignLast='justify';move(b,rest);return rest}
function move(b,rest){if(b.getAttribute('data-brk')=='after')b.removeAttribute('data-brk');else rest.removeAttribute('data-brk');if(b.hasAttribute('data-sect'))b.removeAttribute('data-sect')}
function cutRow(tr,lim){if(!tr.cells.length||tr.querySelector('[rowspan]'))return null;var r2=tr.cloneNode(false),stay=false,went=false;
 var plan=[];each(tr.cells,function(td){var ch=td.children,at=-1;for(var i=0;i<ch.length;i++)if(ch[i].getBoundingClientRect().bottom>lim-3){at=i;break}
  plan.push(at);if(at!=0&&td.textContent.trim())stay=true;if(at>=0)went=true;else if(!ch.length&&td.getBoundingClientRect().bottom>lim&&td.textContent.trim())went=went});
 if(!went)return null;
 each(tr.cells,function(td,i){var c2=td.cloneNode(false),at=plan[i];if(at>=0){var k=td.children[at],p=cutP(k,lim-4);if(p){k.removeAttribute('data-cut');k._o=null;c2.appendChild(p);p.removeAttribute('data-cont');at++;stay=true}
   var mv=Array.prototype.slice.call(td.children,at);each(mv,function(x){c2.appendChild(x)})}
  c2.style.borderTop='hidden';r2.appendChild(c2)});
 var got=!!r2.textContent.trim()||!!r2.querySelector('img,svg');if(!stay||!got){each(r2.cells,function(c2,i){while(c2.firstChild)tr.cells[i].appendChild(c2.firstChild)});return stay?1:null}
 r2.style.height='';tr.style.height='';return r2}
function cutT(w,lim,cut){var t=tblOf(w);if(!t||w.hasAttribute('data-newtbl')||!t.rows.length)return null;var rows=t.rows,hd=0,i;while(hd<rows.length&&(rows[hd].hasAttribute('data-th')||rows[hd].hasAttribute('data-rh')))hd++;if(hd>=rows.length)hd=0;
 if(t.getBoundingClientRect().bottom<=lim+1)return null;
 var o=null;if(cut&&!w._o&&!w.hasAttribute('data-cont'))o=w.cloneNode(true);
 fix(t);var k=0;while(k<rows.length&&rows[k].getBoundingClientRect().bottom<=lim+1)k++;if(k>=rows.length)k=rows.length-1;
 var part=null;if(cut&&k<rows.length&&lim-rows[k].getBoundingClientRect().top>60)part=cutRow(rows[k],lim);
 if(part===1){k++;if(k>=rows.length)return null}else if(part){rows[k].parentNode.insertBefore(part,rows[k].nextSibling);k++}
 var sp=function(j){for(var a=Math.max(0,j-60);a<j;a++){var cs=rows[a].cells;for(var c=0;c<cs.length;c++)if(cs[c].rowSpan>1&&a+cs[c].rowSpan>j)return false}return true};
 if(t.querySelector('[rowspan]')){var k0=k;while(k>hd&&!sp(k))k--;if(k<=hd)k=k0}
 if(k<=hd){if(!w._o&&!w._multi)unfix(w);return null}
 var w2=w.cloneNode(false),t2;if(w===t)t2=w2;else{t2=t.cloneNode(false);w2.appendChild(t2)}
 var cg=t.querySelector(':scope > colgroup');if(cg)t2.appendChild(cg.cloneNode(true));var tb=document.createElement('tbody');t2.appendChild(tb);
 if(cut)for(i=0;i<hd;i++){var h=rows[i].cloneNode(true);h.setAttribute('data-rh','1');each(h.querySelectorAll('[data-p],[data-r]'),function(x){x.removeAttribute('data-p');x.removeAttribute('data-r')});tb.appendChild(h)}
 var mv=Array.prototype.slice.call(rows,k);if(cut){if(w._rest){mv=mv.concat(w._rest);w._rest=null}if(mv.length>60)w2._rest=mv.splice(45)}each(mv,function(x){tb.appendChild(x)});
 w2.setAttribute('data-cont','1');w2.removeAttribute('data-cut');w2.style.marginTop='0';t2.style.marginTop='0';
 if(cut){if(o){w._o=o;w.setAttribute('data-cut','1')}}else{w2.setAttribute('data-tc','1');w2._t=w._t||w;w2._t._multi=1}
 move(w,w2);return w2}
function fix(t){if(t._st!==undefined||t.querySelector(':scope > colgroup'))return;var best=null,n=0;for(var i=0;i<t.rows.length&&i<80;i++){var cs=t.rows[i].cells,ok=true;for(var j=0;j<cs.length;j++)if(cs[j].colSpan>1){ok=false;break}if(ok&&cs.length>n){n=cs.length;best=t.rows[i]}}
 if(!best)return;var W=t.offsetWidth,cg=document.createElement('colgroup');cg.setAttribute('data-q','1');each(best.cells,function(c){var x=document.createElement('col');x.style.width=c.getBoundingClientRect().width+'px';cg.appendChild(x)});
 t._st=t.getAttribute('style');t.insertBefore(cg,t.firstChild);t.style.tableLayout='fixed';t.style.width=W+'px'}
/* --- tab to'xtashlari --- */
function tabs(b){var ts=b.querySelectorAll('.tab');if(!ts.length)return;var cs=getComputedStyle(b),q0=b.getBoundingClientRect(),z=S.view=='mobile'&&b.offsetWidth?q0.width/b.offsetWidth:1,pl=parseFloat(cs.marginLeft)||0,L=q0.left/z+parseFloat(cs.paddingLeft)-pl,W=q0.width/z+pl;
 var st=(b.getAttribute('data-ts')||'').split(';').filter(function(x){return x}).map(function(x){var p=x.split(':');return{x:p[0]*PX,v:p[1],l:p[2]}}).sort(function(a,z){return a.x-z.x});
 if(b.closest('.hf')&&!st.length)st=[{x:W/2,v:'center'},{x:W,v:'right'}];
 for(var i=0;i<ts.length;i++){var t=ts[i];t.style.width='0px';t.classList.remove('dot');var x=t.getBoundingClientRect().left/z-L,s=null;for(var j=0;j<st.length;j++)if(st[j].x>x+1){s=st[j];break}
  if(!s){t.style.width=Math.max(4,(Math.floor(x/48+.02)+1)*48-x)+'px';continue}
  var to=Math.min(s.x,W),w=to-x;if(s.v!='left'&&s.v!='num'&&s.v!='start'){var r=document.createRange();r.setStartAfter(t);if(ts[i+1])r.setEndBefore(ts[i+1]);else r.setEndAfter(b.lastChild);var q=r.getClientRects(),a=1e9,e=0;each(q,function(c){if(c.width){a=Math.min(a,c.left);e=Math.max(e,c.right)}});
   var sw=e>a?(e-a)/z:0;w-=s.v=='center'?sw/2:sw+(s.v=='decimal'?0:.5)}
  t.style.width=Math.max(3,w)+'px';if(s.l=='dot'||s.l=='middleDot'||s.l=='hyphen')t.classList.add('dot')}}
/* --- kolontitul va izohlar --- */
function setSec(pg,si,first,no){var s=SEC[si],v=first&&s.tp?'f':PG.eo&&no%2==0?'e':'d',key=si+v+(S.editing?1:0);pg._no=no;pg._si=si;if(pg._key==key)return;pg._key=key;
 each(Array.prototype.slice.call(pg.querySelectorAll(':scope > .hf')),function(h){h.remove()});
 pg.style.width=s.w+'pt';pg.style.minHeight=s.h+'pt';var pt=s.mt*PX,pb=s.mb*PX;
 function put(k,top){var id=s.hf[k+v];if(id===undefined&&v=='e')id=s.hf[k+'d'];if(id===undefined||id<0)return 0;var src=document.getElementById('hf'+id);if(!src)return 0;
  var d=document.createElement('div');d.className='hf '+(top?'hd':'ft');d.contentEditable='false';d.innerHTML=src.innerHTML;d.style.left=s.ml+'pt';d.style.right=s.mr+'pt';if(top)d.style.top=s.hd+'pt';else d.style.bottom=s.fd+'pt';
  if(top)pg.insertBefore(d,pg.firstChild);else pg.appendChild(d);each(d.children,tabs);return d.offsetHeight}
 var hh=put('h',true),fh=put('f',false);if(hh)pt=Math.max(pt,s.hd*PX+hh);if(fh)pb=Math.max(pb,s.fd*PX+fh);pt=Math.min(pt,s.h*PX*.45);pb=Math.min(pb,s.h*PX*.45);
 pg.style.padding=pt+'px '+s.mr+'pt '+pb+'px '+s.ml+'pt';pg._pb=pb}
function addNotes(pg,b){var q=b.querySelectorAll?b.querySelectorAll('[data-fn]'):[],out=[];if(!q.length)return out;var f=pg.querySelector(':scope > .fnt'),s=SEC[pg._si];
 each(q,function(x){var n=document.querySelector('#hfs [data-note="'+x.getAttribute('data-fn')+'"]');if(!n)return;if(!f){f=document.createElement('div');f.className='fnt';f.contentEditable='false';f.style.left=s.ml+'pt';f.style.right=s.mr+'pt';f.style.bottom=pg._pb+'px';pg.appendChild(f)}
  var c=n.cloneNode(true);f.appendChild(c);out.push(c)});return out}
function dropNotes(pg,l){each(l,function(x){x.remove()});var f=pg.querySelector(':scope > .fnt');if(f&&!f.children.length)f.remove()}
function clear(p){var f=p.querySelectorAll(':scope > .fnt');each(Array.prototype.slice.call(f),function(x){x.remove()})}
/* --- asosiy sahifalash: kerakli bloklargina ko'chiriladi --- */
function mtabs(bs){each(bs,function(b){if(b.querySelector&&b.querySelector('.tab')){each(b.querySelectorAll('.tab'),function(t){t.style.width='';t.classList.remove('dot')});if(b.hasAttribute('data-ts'))tabs(b)}})}
function flow(){var r=R();if(!r||!PG)return;unsplit();var bs=blocks(),ps=pagesOf(),cut=!S.snap&&!S.editing,i;r.style.transform='none';r.style.zoom='';
 each(ps,clear);
 if(S.view=='mobile'){var p0=ps[0]||r.appendChild(mkPage());p0._key=null;p0.removeAttribute('style');each(ps,function(p,k){each(Array.prototype.slice.call(p.querySelectorAll(':scope > .hf')),function(h){h.remove()})});
  var last=null;each(bs,function(b){if(b.parentNode!==p0||b.previousElementSibling!==last)p0.insertBefore(b,last?last.nextSibling:p0.firstChild);last=b});each(ps,function(p,k){if(k)p.remove()});
  var nt=document.querySelectorAll('#hfs .note');if(nt.length){var f=document.createElement('div');f.className='fnt';f.contentEditable='false';each(nt,function(n){f.appendChild(n.cloneNode(true))});p0.appendChild(f)}
  r.style.zoom=fzk==1?'':fzk;mtabs(bs);fit();return}
 var W=0;each(SEC,function(s){W=Math.max(W,s.w)});r.style.width=(W*PX+24)+'px';r.style.marginLeft='0';
 if(cut&&!S.keep)each(ps,function(p,k){if(k)p.remove()}),ps=ps.slice(0,1);
 var pi=-1,pg=null,host=null,prev=null,cnt=0,si=0,no=0,moved=null,notes=[];
 if(cut&&ps[0])each(bs,function(b){b.remove()});
 function next(first){if(cut&&pg)pg.style.display='none';pi++;while(ps.length<=pi){var np=mkPage();r.appendChild(np);ps.push(np)}pg=ps[pi];var s=SEC[si];no=first&&s.st>=0?s.st:no+1;setSec(pg,si,!!first,no);prev=null;cnt=0;host=pg;cols()}
 function cols(){var s=SEC[si];host=pg;if(cut&&s.cols>1){host=document.createElement('div');host.className='cols';host.setAttribute('data-colw','1');host.style.columnCount=s.cols;host.style.columnGap=s.gap+'pt';var f=pg.querySelector(':scope > .ft');pg.insertBefore(host,f);prev=null}}
 function put(b){var ref=prev&&prev.parentNode===host?prev.nextSibling:host.firstChild;while(ref&&ref.classList&&deco(ref)&&ref.classList.contains('hd'))ref=ref.nextSibling;
  if(b.parentNode!==host||b!==ref)host.insertBefore(b,ref);prev=b;cnt++}
 function lim(){var q=pg.getBoundingClientRect(),f=pg.querySelector(':scope > .fnt');return q.top+SEC[si].h*PX-pg._pb-(f?f.offsetHeight+4:0)}
 function isHd(b){return /^H[1-6]$/.test(b.tagName)||b.hasAttribute('data-kwn')}
 next(true);
 for(i=0;i<bs.length;i++){var b=bs[i],br=brkOf(b);if(br=='before'&&cnt&&moved!==b)next();
  put(b);if(b.querySelector&&b.querySelector('.tab'))tabs(b);notes=addNotes(pg,b);var L=lim();
  /* uzun jadval bo'lak-bo'lak joylanadi (tezlik uchun) */
  while(b._rest&&b.getBoundingClientRect().bottom<=L){var tb0=tblOf(b).tBodies[0],ad=b._rest.splice(0,30);if(!b._rest.length)b._rest=null;each(ad,function(x){tb0.appendChild(x)})}
  var box=(host===pg?b:host).getBoundingClientRect();
  if(box.bottom>L+.5){var rest=null;
   if(host===pg){rest=tblOf(b)&&b.tagName!='P'?cutT(b,L,cut):cut?cutP(b,L):null}
   if(rest){if(notes.length){dropNotes(pg,notes);addNotes(pg,b)}bs.splice(i+1,0,rest);next();continue}
   if(cnt>1&&moved!==b){dropNotes(pg,notes);var carry=[b],q=b.previousElementSibling,c0=cnt-1;while(q&&!deco(q)&&isHd(q)&&c0>1&&carry.length<4){carry.unshift(q);q=q.previousElementSibling;c0--}
    var hs=host;next();moved=b;each(carry,function(x){if(x!==b){put(x);tabs(x)}});if(hs!==host&&hs.classList.contains('cols')&&!hs.children.length)hs.remove();i--;continue}}
  var se=b.getAttribute('data-sect');if(se!=null&&SEC[+se+1]){var last=i==bs.length-1;si=+se+1;if(SEC[si].ty=='c'){if(SEC[si].st>=0)no=SEC[si].st;if(SEC[si].cols>1||host!==pg){cols();if(host===pg)prev=pg.querySelector(':scope > .cols:last-of-type')||b}}else if(!last){next(true);continue}}
  if(br=='after'&&i<bs.length-1)next()}
 for(i=ps.length-1;i>pi;i--){ps[i].remove();ps.pop()}
 if(cut)each(ps,function(p){p.style.display=''});nb=ps.length;var tot=nb;
 /* oxirgi blokning pastki oralig'i varaqni cho'zmasin */
 var HH=[];each(ps,function(p,k){var e=p.lastElementChild;while(e&&deco(e))e=e.previousElementSibling;HH[k]=!e||e.offsetTop+e.offsetHeight<=SEC[p._si].h*PX-p._pb+2});each(ps,function(p,k){p.style.height=HH[k]?SEC[p._si].h+'pt':''});
 each(ps,function(p){each(p.querySelectorAll('.fpg'),function(x){x.textContent=p._no});each(p.querySelectorAll('.fnp'),function(x){x.textContent=tot});if(p.querySelector('.hf .fpg,.hf .fnp'))each(p.querySelectorAll('.hf > *'),tabs)});fit()}
/* Tahrirda qayta sahifalash: kursor va tanlov saqlanadi. */
function reflow(){if(K!='docx'||S.view=='mobile'||!PG)return;var s=getSelection(),sc=null,so=0,ec=null,eo=0;if(s.rangeCount){var r0=s.getRangeAt(0);sc=r0.startContainer;so=r0.startOffset;ec=r0.endContainer;eo=r0.endOffset}
 var act=document.activeElement,y=scrollY;flow();if(Math.abs(scrollY-y)>1)scrollTo(0,y);
 if(sc&&document.contains(sc)&&S.editing){var host=(sc.nodeType==1?sc:sc.parentElement).closest('.page');if(host&&host!==act)host.focus({preventScroll:true});
  try{var r=document.createRange();r.setStart(sc,so);var ok=ec&&document.contains(ec);r.setEnd(ok?ec:sc,ok?eo:so);s.removeAllRanges();s.addRange(r)}catch(e){}}fit()}
function cw(){return document.documentElement.clientWidth}
function fit(){if(K=='xlsx'){sizeSheet();each(document.querySelectorAll('.a4'),fitA4);return}if(K!='docx')return;var r=R(),w=document.getElementById('docwrap');if(!r||!PG)return;
 if(S.view=='mobile'){r.style.transform='';r.style.width='';r.style.marginLeft='';w.style.height='';return}
 var W=0;each(SEC,function(s){W=Math.max(W,s.w)});W=W*PX+24;var k=Math.min(1,cw()/W)*Z;r.style.width=W+'px';r.style.transformOrigin='0 0';r.style.transform='scale('+k+')';r.style.marginLeft=Math.max(0,(cw()-W*k)/2)+'px';w.style.height=Math.ceil(r.offsetHeight*k)+'px'}
/* --- Excel: varaq o'lchami, muzlatilgan qatorlar, rasmlar, A4 betlar --- */
function curSh(){var s=document.querySelectorAll('.sheet');for(var i=0;i<s.length;i++)if(s[i].style.display!='none')return i;return 0}
function shs(){return document.querySelectorAll('.sheet')}
function sizeSheet(){var h=document.querySelector('.xhead'),hh=h?h.offsetHeight:0;each(shs(),function(s){var d=S.view=='desktop';s.style.zoom=d&&XZ!=1?XZ:'';s.style.height=d?Math.max(120,document.documentElement.clientHeight-hh)/XZ+'px':'auto'})}
function decorate(i){var sh=shs()[i];if(!sh||sh._dec||S.view!='desktop')return;var t=sh.querySelector('table.x');if(!t||!t.offsetWidth)return;sh._dec=1;
 var fr=(t.getAttribute('data-fr')||'0,0').split(','),fy=Math.min(+fr[0],30),fx=Math.min(+fr[1],12),y=t.rows[0].offsetHeight,r,c;
 if(fy||fx){for(r=1;r<=fy&&r<t.rows.length;r++){var cs=t.rows[r].cells,h=t.rows[r].offsetHeight;each(cs,function(td){td.classList.add('fz');td.style.top=y+'px';if(!td.style.backgroundColor)td.classList.add('fzb')});y+=h}
  if(fx){var X=[t.rows[0].cells[0].offsetWidth];for(c=1;c<=fx;c++)X.push(X[c-1]+(t.rows[0].cells[c]?t.rows[0].cells[c].offsetWidth:0));
   for(r=0;r<t.rows.length;r++){var q=t.rows[r].cells;for(c=1;c<q.length;c++){var id=q[c].getAttribute('data-c'),ix=r==0?c-1:id?colOf(id):c-1;if(ix>=fx)break;q[c].classList.add('fz');q[c].style.left=X[ix]+'px';if(r&&!q[c].style.backgroundColor)q[c].classList.add('fzb');q[c].style.zIndex=r<=fy?6:3}}}}
 each(sh.querySelectorAll('.dw'),function(d){var a=d.getAttribute('data-at').split(',').map(Number),ex=d.getAttribute('data-ex'),x=colX(t,a[0])+a[1],yy=rowY(t,a[2])+a[3],w,h2;
  if(ex){ex=ex.split(',');w=+ex[0];h2=+ex[1]}else{w=colX(t,a[4])+a[5]-x;h2=rowY(t,a[6])+a[7]-yy}d.style.left=x+'px';d.style.top=yy+'px';d.style.width=Math.max(8,w)+'px';d.style.height=Math.max(8,h2)+'px'})}
function colOf(id){var m=id.split('|')[1].match(/^[A-Z]+/)[0],n=0;for(var i=0;i<m.length;i++)n=n*26+m.charCodeAt(i)-64;return n-1}
function colX(t,c){var h=t.rows[0].cells,q=h[c+1]||h[h.length-1];return q.offsetLeft+(h[c+1]?0:q.offsetWidth)}
function rowY(t,r){var q=t.rows[r+1]||t.rows[t.rows.length-1];return q.offsetTop+(t.rows[r+1]?0:q.offsetHeight)}
var PAPER={1:[612,792],3:[792,1224],5:[612,1008],7:[522,756],8:[842,1191],9:[595,842],11:[420,595],12:[729,1032],13:[516,729]};
function a4(i){var sh=shs()[i];if(!sh)return;var old=sh.querySelector('.a4w');if(old)old.remove();var t=sh.querySelector('table.x');if(!t)return;
 var was=B.classList.contains('a4'),disp=sh.style.display;B.classList.remove('a4');B.classList.remove('mobile');sh.style.display='block';
 var ps={};try{ps=JSON.parse(t.getAttribute('data-ps')||'{}')}catch(e){}var pp=PAPER[ps.p]||PAPER[9],W=(ps.l?pp[1]:pp[0])*PX,H=(ps.l?pp[0]:pp[1])*PX,m=(ps.m||[40,40,45,45]).map(function(x){return x*PX});
 var rows=t.rows,nr=Math.min(rows.length-1,4000),cols=t.querySelectorAll(':scope > colgroup > col'),nc=cols.length-1,G=[],r,c,lastR=-1,lastC=-1;
 if(nc<1){nc=0;for(r=0;r<Math.min(rows.length,50);r++)nc=Math.max(nc,rows[r].cells.length-1)}
 for(r=0;r<nr;r++)G.push(new Array(nc));
 for(r=0;r<nr;r++){var cs=rows[r+1].cells,at=0;for(c=1;c<cs.length;c++){while(at<nc&&G[r][at])at++;if(at>=nc)break;var td=cs[c],rs=td.rowSpan||1,cp=td.colSpan||1,o={t:td,r:r,c:at,rs:rs,cs:cp};
   for(var y=r;y<Math.min(nr,r+rs);y++)for(var x=at;x<Math.min(nc,at+cp);x++)G[y][x]=o;
   var st=td.getAttribute('style')||'';if(td.textContent.trim()||/background|border/.test(st)){lastR=Math.max(lastR,Math.min(nr-1,r+rs-1));lastC=Math.max(lastC,Math.min(nc-1,at+cp-1))}at+=cp}}
 var r0=0,c0=0,pa=/^([A-Z]+)(\d+):([A-Z]+)(\d+)/.exec(t.getAttribute('data-pa')||'');if(pa){c0=colOf('|'+pa[1]);r0=+pa[2]-1;lastC=Math.min(nc-1,colOf('|'+pa[3]));lastR=Math.min(nr-1,+pa[4]-1)}
 var cwid=[],rh=[],hx=rows[0].cells;var dws=[];if(!pa)each(sh.querySelectorAll('.dw'),function(d){var a=d.getAttribute('data-at').split(',').map(Number);dws.push([d,a]);var ex=d.getAttribute('data-ex'),q=ex?ex.split(',').map(Number):null,x=a[4],y=a[6],z;if(q){x=a[0];z=q[0]+a[1];while(x<nc-1&&z>(hx[x+1]?hx[x+1].offsetWidth:64)){z-=hx[x+1]?hx[x+1].offsetWidth:64;x++}y=a[2];z=q[1]+a[3];while(y<nr-1&&z>rows[y+1].offsetHeight){z-=rows[y+1].offsetHeight;y++}}lastR=Math.max(lastR,Math.min(nr-1,y));lastC=Math.max(lastC,Math.min(nc-1,x))});
 else each(sh.querySelectorAll('.dw'),function(d){dws.push([d,d.getAttribute('data-at').split(',').map(Number)])});
 if(lastR<0){lastR=Math.min(nr-1,0);lastC=Math.min(nc-1,0)}
 for(c=0;c<nc;c++)cwid.push(hx[c+1]?hx[c+1].offsetWidth:80);for(r=0;r<nr;r++)rh.push(rows[r+1].offsetHeight);
 if(was)B.classList.add('a4');sh.style.display=disp;
 function sum(a,f,l){var s=0;for(var j=f;j<=l;j++)s+=a[j]||0;return s}
 var iw=W-m[0]-m[1],ih=H-m[2]-m[3],tw=sum(cwid,c0,lastC)+1,th=sum(rh,r0,lastR)+1,k=(ps.sc||100)/100*.98;
 if(ps.fit){k=1;if(ps.fw)k=Math.min(k,iw*ps.fw/tw);if(ps.fh)k=Math.min(k,ih*ps.fh/th);k=Math.max(.1,k)}else if(S.fitw!==false&&tw*k>iw&&iw/tw>=.42&&(ps.sc||100)==100)k=iw/tw;
 var CP=[],a=c0,acc=0,j;for(j=c0;j<=lastC;j++){if(j>a&&(acc+cwid[j])*k>iw+1){CP.push([a,j-1]);a=j;acc=0}acc+=cwid[j]}CP.push([a,lastC]);
 var pt=/^(\d+):(\d+)/.exec(t.getAttribute('data-pt')||''),T0=-1,T1=-2;if(pt){T0=pt[1]-1;T1=Math.min(pt[2]-1,nr-1)}var RP=[],hh=0;a=r0;acc=0;
 for(j=r0;j<=lastR;j++){hh=T1>=0&&a>T1?sum(rh,T0,T1):0;if(j>a&&((acc+rh[j]+hh)*k>ih+1||(ps.br||[]).indexOf(j)>=0)){RP.push([a,j-1]);a=j;acc=0}acc+=rh[j]}RP.push([a,lastR]);
 var wrap=document.createElement('div');wrap.className='a4w';var box=document.createElement('div');box.className='a4';wrap.appendChild(box);box._w=W+24;box.style.width=(W+24)+'px';var pn=0,tot=CP.length*RP.length,MAXP=250;
 function hf(code,top,n){if(!code)return'';var L=['','',''],q=1;code.replace(/&("[^"]*"|K[0-9A-Fa-f]{6}|\d+|[A-Za-z&])|([^&]+)/g,function(_,c1,tx){if(tx){L[q]+=tx;return''}if(c1=='L')q=0;else if(c1=='C')q=1;else if(c1=='R')q=2;else if(c1=='P')L[q]+=n;else if(c1=='N')L[q]+=tot;else if(c1=='A')L[q]+=sh.getAttribute('data-name')||'';
   else if(c1=='F')L[q]+=document.title;else if(c1=='D')L[q]+=new Date().toLocaleDateString('ru');else if(c1=='T')L[q]+=new Date().toLocaleTimeString('ru').substring(0,5);else if(c1=='&')L[q]+='&';return''});
  var d=document.createElement('div');d.className='xhf';d.style.left=m[0]+'px';d.style.right=m[1]+'px';d.style[top?'top':'bottom']=Math.max(12,m[top?2:3]*.35)+'px';each(L,function(x){var e=document.createElement('div');e.textContent=x.trim();d.appendChild(e)});return d}
 for(var ci=0;ci<CP.length&&pn<MAXP;ci++)for(var ri=0;ri<RP.length&&pn<MAXP;ri++){pn++;var cr=CP[ci],rr=RP[ri],pg=document.createElement('div');pg.className='xpg';pg.style.width=W+'px';pg.style.height=H+'px';
  var inn=document.createElement('div');inn.className='xin';var sw=sum(cwid,cr[0],cr[1])*k;inn.style.left=(m[0]+(ps.hc?Math.max(0,(iw-sw)/2):0))+'px';inn.style.top=m[2]+'px';inn.style.width=(iw+3)+'px';inn.style.height=(ih+3)+'px';
  var tb=document.createElement('table');tb.className='xa'+(ps.gl?' gl':'');tb.style.width=sum(cwid,cr[0],cr[1])+'px';var cg='<colgroup>';for(c=cr[0];c<=cr[1];c++)cg+='<col style="width:'+cwid[c]+'px">';tb.innerHTML=cg+'</colgroup>';var bd=document.createElement('tbody');tb.appendChild(bd);
  var list=[];if(T1>=0&&rr[0]>T1)for(r=T0;r<=T1;r++)list.push([r,T0,T1]);for(r=rr[0];r<=rr[1];r++)list.push([r,rr[0],rr[1]]);
  each(list,function(l){var r=l[0];if(!rh[r])return;var tr=document.createElement('tr');tr.style.height=rh[r]+'px';for(var c=cr[0];c<=cr[1];c++){var o=G[r][c];if(!o){tr.appendChild(document.createElement('td'));continue}
    var fr=Math.max(o.r,l[1]),fc=Math.max(o.c,cr[0]);if(r!=fr||c!=fc)continue;var td=o.t.cloneNode(true);each(Array.prototype.slice.call(td.attributes),function(x){if(/^(data-|contenteditable|id)/.test(x.name))td.removeAttribute(x.name)});td.classList.remove('fz');td.classList.remove('fzb');td.classList.remove('csel');td.classList.remove('crng');td.style.position='';td.style.top=td.style.left='';td.style.zIndex='';
    if(o.r<fr||o.c<fc)td.textContent='';var hid=0,re=Math.min(o.r+o.rs-1,l[2]);for(var z=fr;z<=re;z++)if(!rh[z])hid++;td.rowSpan=Math.max(1,re-fr+1-hid);td.colSpan=Math.min(o.c+o.cs-1,cr[1])-fc+1;
    if(o.cs==1&&!td.classList.contains('w')&&td.textContent&&(td.style.textAlign==''||td.style.textAlign=='left')){var nx=G[r][c+1];if(nx&&!nx.t.textContent.trim())td.style.overflow='visible'}tr.appendChild(td)}bd.appendChild(tr)});
  var sc=document.createElement('div');sc.className='xsc';sc.style.transform='scale('+k+')';sc.style.width=(iw/k)+'px';sc.appendChild(tb);
  var hOff=T1>=0&&rr[0]>T1?sum(rh,T0,T1):0;each(dws,function(z){var a=z[1],ex=z[0].getAttribute('data-ex'),x=sum(cwid,0,a[0]-1)+a[1],y=sum(rh,0,a[2]-1)+a[3],w,h;if(ex){ex=ex.split(',');w=+ex[0];h=+ex[1]}else{w=sum(cwid,0,a[4]-1)+a[5]-x;h=sum(rh,0,a[6]-1)+a[7]-y}
   var px=sum(cwid,0,cr[0]-1),py=sum(rh,0,rr[0]-1);if(x+w<=px||x>px+sum(cwid,cr[0],cr[1])||y+h<=py||y>py+sum(rh,rr[0],rr[1]))return;var d=document.createElement('div');d.className='dw';d.style.cssText='display:block!important;left:'+(x-px)+'px;top:'+(y-py+hOff)+'px;width:'+Math.max(8,w)+'px;height:'+Math.max(8,h)+'px';d.innerHTML=z[0].innerHTML;sc.appendChild(d)});
  inn.appendChild(sc);pg.appendChild(inn);var h1=hf(t.getAttribute('data-ph'),true,pn),f1=hf(t.getAttribute('data-pf'),false,pn);if(h1)pg.appendChild(h1);if(f1)pg.appendChild(f1);box.appendChild(pg)}
 box._n=pn;box._paper=[W/PX,H/PX];sh.appendChild(wrap);fitA4(box)}
function fitA4(b){if(!b||!b._w)return;var k=Math.min(1,cw()/b._w)*Z;b.style.transform='scale('+k+')';b.style.marginLeft=Math.max(0,(cw()-b._w*k)/2)+'px';b.parentNode.style.height=Math.ceil(b.offsetHeight*k)+'px'}
function sheet(i){if(K!='xlsx')return;sizeSheet();if(S.view=='a4'){var s=shs()[i];if(s&&!s.querySelector('.a4w'))a4(i);else if(s)fitA4(s.querySelector('.a4'));scrollTo(0,0)}else decorate(i)}
/* --- mobil: slayd konspekti va jadval kartalari --- */
function esc(t){return t.replace(/&/g,'&amp;').replace(/</g,'&lt;')}
function outline(on){var o=document.getElementById('outline');if(!o)return;if(on){var h='';each(document.querySelectorAll('.slide-wrap'),function(w,i){var t='',first=true;each(w.querySelectorAll('.sp'),function(sp){if(sp.querySelector('.sp'))return;
   each(sp.querySelectorAll('p,td'),function(p){if(p.tagName=='P'&&p.closest('td'))return;var x=p.innerText?p.innerText.trim():p.textContent.trim();if(x){t+=first?'<h3>'+esc(x)+'</h3>':'<p>'+esc(x)+'</p>';first=false}});
   each(sp.querySelectorAll('img'),function(m){if(m.naturalWidth>90||m.width>90)t+='<img src="'+m.src+'">'});each(sp.querySelectorAll('svg.chart'),function(m){t+=m.outerHTML})});
  h+='<div class="oc" data-b="'+i+'"><div class="on">'+(i+1)+'</div>'+(t||'<p style="color:#999">—</p>')+'</div>'});o.innerHTML=h;o.style.zoom=fzk==1?'':fzk}}
function cards(on){each(shs(),function(sh){var t=sh.querySelector('table.x'),cd=sh.querySelector('.cards');if(!t)return;if(!on)return;if(cd)cd.remove();cd=document.createElement('div');cd.className='cards';var rows=t.rows,h='',hr=1,c,r;
  /* sarlavha qatori: birinchi 12 qatordan eng ko'p matnli katagi bori */
  var best=0;for(r=1;r<Math.min(rows.length,13);r++){var n=0;for(c=1;c<rows[r].cells.length;c++){var q=rows[r].cells[c],v=q.textContent.trim();if(v&&isNaN(v.replace(/[ ,%]/g,'')))n++}if(n>best){best=n;hr=r}}
  for(r=1;r<hr;r++){var tt=[];for(c=1;c<rows[r].cells.length;c++){var v0=rows[r].cells[c].textContent.trim();if(v0)tt.push(v0)}if(tt.length)h+='<div class="ct">'+esc(tt.join(' · '))+'</div>'}
  var head=rows[hr],k=0;for(r=hr+1;r<rows.length&&k<3000;r++){if(rows[r].style.display=='none')continue;var cs=rows[r].cells,line='';for(c=1;c<cs.length;c++){var v2=cs[c].textContent.trim();if(!v2)continue;var hc=head&&head.cells[c]?head.cells[c].textContent.trim():'';if(!hc)hc=rows[0].cells[c]?rows[0].cells[c].textContent:'';
    line+='<div class="kv"><span>'+esc(hc)+'</span><b>'+esc(v2)+'</b></div>'}if(line){k++;h+='<div class="card"><div class="rn">'+cs[0].textContent+'</div>'+line+'</div>'}}
  if(!k&&best){var l2='';for(c=1;c<head.cells.length;c++){var v3=head.cells[c].textContent.trim();if(v3)l2+='<div class="kv"><b>'+esc(v3)+'</b></div>'}h+='<div class="card">'+l2+'</div>'}
  each(sh.querySelectorAll('.dw'),function(d){h+='<div class="card">'+d.innerHTML+'</div>'});cd.innerHTML=h||'<p style="padding:16px">—</p>';cd.style.zoom=fzk==1?'':fzk;sh.appendChild(cd)})}
function setView(v){init();var keep=at();S.view=v;B.classList.toggle('mobile',v=='mobile');B.classList.toggle('a4',v=='a4');
 if(K=='docx')flow();else if(K=='pptx'){outline(v=='mobile');if(v!='mobile'&&window.fit)window.fit()}else if(K=='xlsx'){cards(v=='mobile');if(v=='a4'){each(document.querySelectorAll('.a4w'),function(x){x.remove()});a4(curSh())}sizeSheet();if(v=='desktop')decorate(curSh())}
 if(K!='xlsx')to(keep,true);else scrollTo(0,0)}
/* --- joylashuv, sahifalar, mundarija --- */
function units(){if(K=='docx')return R()?R().querySelectorAll('[data-b]'):[];if(K=='pptx')return S.view=='mobile'?document.querySelectorAll('#outline .oc'):document.querySelectorAll('.slide-wrap');return[]}
function firstVis(l,off){var a=0,z=l.length-1;while(a<z){var m=(a+z)>>1;if(l[m].getBoundingClientRect().bottom>off)z=m;else a=m+1}return a}
function at(){if(K=='xlsx')return curSh();var u=units();if(!u.length)return 0;var i=firstVis(u,8);return K=='docx'?+u[i].getAttribute('data-b'):i}
function to(b,quick){if(K=='xlsx'){if(window.show&&shs()[b])window.show(b);return}var e=K=='docx'?R()&&R().querySelector('[data-b="'+b+'"]'):units()[b];if(!e)return;if(!b){scrollTo(0,0);return}
 var y=e.getBoundingClientRect().top+scrollY-(K=='docx'&&S.view=='desktop'?24:8);try{scrollTo({top:y,behavior:quick?'auto':'smooth'})}catch(x){scrollTo(0,y)}}
function pageEls(){if(K=='docx')return S.view=='mobile'?[]:pagesOf();if(K=='pptx')return units();if(K=='xlsx'&&S.view=='a4'){var s=shs()[curSh()];return s?s.querySelectorAll('.xpg'):[]}return[]}
function pos(){var p=pageEls();if(p.length)return JSON.stringify({p:firstVis(p,innerHeight*.45)+1,n:p.length,b:at()});var H=document.documentElement.scrollHeight-innerHeight;return JSON.stringify({p:0,n:0,f:H>0?Math.round(Math.min(1,scrollY/H)*100):100,b:at()})}
function go(n){var p=pageEls()[n-1];if(p){var y=p.getBoundingClientRect().top+scrollY-8;scrollTo(0,y)}}
function heads(){var hs=[];each(R().querySelectorAll('h1,h2,h3,h4,h5,h6'),function(h){if(!h.hasAttribute('data-cont')&&h.textContent.trim())hs.push([h,+h.tagName[1]])});
 if(!hs.length)each(R().querySelectorAll('.page > p,.cols > p'),function(p){var t=p.textContent.trim();if(!t||t.length>110||hs.length>300||/[,;]$/.test(t))return;var w=document.createTreeWalker(p,NodeFilter.SHOW_TEXT),n,all=true;while(n=w.nextNode()){if(n.data.trim()&&!n.parentElement.closest('.bul')&&(parseInt(getComputedStyle(n.parentElement).fontWeight)||400)<600){all=false;break}}if(all)hs.push([p,/^\d+\.\d/.test(t)?2:1])});return hs}
function toc(){var o=[];if(K=='docx'&&R())each(heads(),function(h){var b=h[0].closest('[data-b]'),p=h[0].closest('.page');o.push({t:h[0].textContent.replace(/\s+/g,' ').trim().substring(0,140),l:h[1],b:b?+b.getAttribute('data-b'):0,p:S.view=='mobile'||!p?0:pagesOf().indexOf(p)+1})});
 else if(K=='pptx')each(document.querySelectorAll('.slide-wrap'),function(w,i){var t='';each(w.querySelectorAll('.sp p'),function(p){if(!t)t=p.textContent.trim()});o.push({t:t.substring(0,120)||'—',l:1,b:i,p:i+1})});
 else if(K=='xlsx')each(shs(),function(s,i){o.push({t:s.getAttribute('data-name')||('#'+(i+1)),l:1,b:i,p:0})});return JSON.stringify(o)}
function say(){var o=[];if(K=='docx'){var m={},ks=[];each(units(),function(e){var b=e.getAttribute('data-b'),t='';if(tblOf(e)&&e.tagName!='P')each(e.querySelectorAll('tr:not([data-rh])'),function(tr){var c=[];each(tr.cells,function(td){var x=td.textContent.trim();if(x)c.push(x)});if(c.length)t+=c.join(', ')+'. '});else if(e.hasAttribute('data-pn'))return;else t=e.textContent;
   if(m[b]===undefined){m[b]='';ks.push(b)}m[b]+=t});each(ks,function(b){var t=m[b].replace(/\s+/g,' ').trim();if(t)o.push({b:+b,t:t})})}
 else if(K=='pptx')each(document.querySelectorAll('.slide-wrap'),function(w,i){var t=[];each(w.querySelectorAll('.sp p,.sp td'),function(p){if(p.tagName=='P'&&p.closest('td'))return;var x=p.textContent.trim();if(x)t.push(x)});if(t.length)o.push({b:i,t:t.join('. ')})});return JSON.stringify(o)}
function mark(b){each(document.querySelectorAll('.say'),function(e){e.classList.remove('say');if(!e.className)e.removeAttribute('class')});if(b<0)return;if(K=='pptx'){to(b);return}var l=R().querySelectorAll('[data-b="'+b+'"]');each(l,function(e){e.classList.add('say')});
 if(l[0]){var q=l[0].getBoundingClientRect();if(q.top<70||q.bottom>innerHeight-150){var y=q.top+scrollY-innerHeight*.28;try{scrollTo({top:y,behavior:'smooth'})}catch(x){scrollTo(0,y)}}}}
function theme(t){each(['sepia','green','dark'],function(x){B.classList.toggle('th-'+x,x==t)})}
function fz(k){fzk=k;if(K=='docx'){if(S.view=='mobile'){var a=at();R().style.zoom=k==1?'':k;mtabs(R().querySelectorAll('[data-ts]'));to(a,true)}}else if(K=='pptx'){var o=document.getElementById('outline');if(o)o.style.zoom=k}else if(K=='xlsx'){each(document.querySelectorAll('.cards'),function(c){c.style.zoom=k});}}
function fitw(on){S.fitw=on;if(S.view=='a4')setView('a4')}
/* PDF'ning mobil ko'rinishi: asl sahifa raqami bo'yicha o'tish */
function pn(n){var e=document.querySelector('[data-pn="'+n+'"]');if(e)scrollTo(0,n<2?0:e.getBoundingClientRect().top+scrollY-6)}
function curpn(){var l=document.querySelectorAll('[data-pn]'),r=1;for(var i=0;i<l.length;i++){if(l[i].getBoundingClientRect().top<innerHeight*.4)r=+l[i].getAttribute('data-pn');else break}return r}
/* Chop etish / PDF: ekrandagi qog'oz betlar aynan shu o'lchamda chiqadi. Qog'oz o'lchamini (pt) qaytaradi. */
function prep(){zoomTo(1);theme('');mark(-1);B.classList.add('prep');var w=595,h=842;if(K=='docx'){if(S.view!='desktop')setView('desktop');R().style.transform='none';R().style.width='auto';w=SEC[0].w;h=SEC[0].h;
  each(pagesOf(),function(p){var s=SEC[p._si||0];if(p.offsetHeight<=s.h*PX+12){p.style.height=(s.h*PX-1)+'px';p.style.minHeight='0';p.style.overflow='hidden'}if(s.w>w+2)p.style.zoom=w/s.w})}
 else if(K=='xlsx'){S.view='a4';B.classList.remove('mobile');each(shs(),function(s,i){var e=0;a4(i)});B.classList.add('a4');each(shs(),function(s){s.style.display='block'});var b=document.querySelector('.a4w .a4');if(b&&b._paper){w=b._paper[0];h=b._paper[1]}
  each(document.querySelectorAll('.a4w .a4'),function(b){b.style.transform='none';b.style.width='auto';each(b.children,function(p){p.style.height=(b._paper[1]*PX-1)+'px';if(b._paper[0]>w+2)p.style.zoom=w/b._paper[0]})})}
 else if(K=='pptx'){var s=document.querySelector('.slide');if(S.view!='desktop')setView('desktop');if(s){w=842;h=w*s.offsetHeight/s.offsetWidth}each(document.querySelectorAll('.slide-wrap'),function(x){x.style.width=(w*PX)+'px';x.style.margin='0'});if(window.fit)window.fit()}
 var st=document.getElementById('prst')||document.createElement('style');st.id='prst';st.textContent='@page{size:'+w+'pt '+h+'pt;margin:0}@media print{.slide-wrap{width:'+(w*PX)+'px!important;height:'+(h*PX-1)+'px!important;margin:0!important;break-after:page;overflow:hidden}}';document.head.appendChild(st);return JSON.stringify({w:w,h:h})}
function unprep(){B.classList.remove('prep');var st=document.getElementById('prst');if(st)st.remove();if(K=='docx'){each(pagesOf(),function(p){p._key=null;p.style.height='';p.style.overflow='';p.style.zoom=''});flow()}else if(K=='xlsx'){var i=0;each(document.querySelectorAll('.tabs button'),function(b,k){if(b.className=='on')i=k});each(shs(),function(s,k){s.style.display=k==i?'block':'none'});each(document.querySelectorAll('.a4w'),function(x){x.remove()});setView('desktop')}
 else if(K=='pptx'){each(document.querySelectorAll('.slide-wrap'),function(x){x.style.width='';x.style.margin=''});if(window.fit)window.fit()}}
/* EPUB: ichma-ich o'ramlarni yoyib, bloklarni sahifalashga moslash */
var BLK=/^(P|DIV|SECTION|ARTICLE|MAIN|HEADER|FOOTER|ASIDE|NAV|H[1-6]|UL|OL|LI|TABLE|BLOCKQUOTE|PRE|FIGURE|FIGCAPTION|HR|DL|DT|DD|CENTER|FORM|ADDRESS|HGROUP)$/;
function flat(pg){var out=[];function walk(el,brk){var run=null;function flush(){if(run&&(run.textContent.trim()||run.querySelector('img,svg')))out.push(run);run=null}
  each(Array.prototype.slice.call(el.childNodes),function(n){if(n.nodeType==8)return;if(n.nodeType==1&&BLK.test(n.tagName)){flush();var wrap=/^(DIV|SECTION|ARTICLE|MAIN|HEADER|FOOTER|ASIDE|NAV|CENTER|BLOCKQUOTE|FIGURE|DL|HGROUP|UL|OL|FORM)$/.test(n.tagName);
    if(!wrap){out.push(n);return}var kids=false;each(n.children,function(c){if(BLK.test(c.tagName))kids=true});
    var i0=out.length;if(kids){walk(n);if(n.tagName=='UL'||n.tagName=='OL'){var num=+(n.getAttribute('start')||1);for(var j=i0;j<out.length;j++){var li=out[j];if(li.tagName=='LI'&&!li._d){var p=document.createElement('p');p.style.marginLeft='22pt';p.style.textIndent='-14pt';var b=document.createElement('span');b.className='bul';b.style.cssText='display:inline-block;min-width:14pt;text-indent:0';b.textContent=n.tagName=='OL'?(num++)+'.':'•';p.appendChild(b);while(li.firstChild)p.appendChild(li.firstChild);p._d=1;out[j]=p}else if(li.style)li.style.marginLeft=((parseFloat(li.style.marginLeft)||0)+22)+'pt'}}
     else if(n.tagName=='BLOCKQUOTE')for(var q=i0;q<out.length;q++)out[q].style.marginLeft='22pt'}
    else{var d=document.createElement('p');if(n.tagName=='CENTER')d.style.textAlign='center';while(n.firstChild)d.appendChild(n.firstChild);if(n.id)d.id=n.id;if(d.textContent.trim()||d.querySelector('img,svg'))out.push(d)}
    if(n.getAttribute('data-brk')&&out[i0])out[i0].setAttribute('data-brk','before');return}
   if(n.nodeType==3&&!n.data.trim()&&!run)return;if(!run)run=document.createElement('p');run.appendChild(n)});flush()}walk(pg);pg.innerHTML='';each(out,function(e){pg.appendChild(e)})}
var ready=false;function init(){if(ready)return;ready=true;if(K=='docx'){try{PG=JSON.parse(B.getAttribute('data-pg'));SEC=PG.s}catch(e){}if(B.hasAttribute('data-flat'))each(pagesOf(),flat);var n=0;each(pagesOf(),function(p){each(p.children,function(c){c.setAttribute('data-b',n++)})});flow()}
 else if(K=='xlsx'){sizeSheet();decorate(curSh())}
 /* shriftlar yuklangach o'lchamlar o'zgaradi — qayta joylash */
 if(document.fonts&&document.fonts.status=='loading')document.fonts.ready.then(function(){if(K=='docx'){if(S.editing)reflow();else{var a=at();flow();if(a)to(a,true)}}else if(K=='pptx'&&window.fit)window.fit()})}
document.addEventListener('click',function(e){if(S.editing)return;var a=e.target.closest&&e.target.closest('a');if(!a)return;var h=a.getAttribute('data-a')||'',t=null;if(h)t=document.querySelector('[data-bm~="'+h.replace(/["\\]/g,'')+'"]');else{var u=a.getAttribute('href')||'';if(u.indexOf('#')>=0&&!/^[a-z]+:/i.test(u)){var id=decodeURIComponent(u.split('#')[1]||'');t=id&&document.getElementById(id)}else return}
 e.preventDefault();if(t)scrollTo(0,t.getBoundingClientRect().top+scrollY-20)});
/* --- chimdib kattalashtirish va UZOQLASHTIRISH ---
 WebView sahifani 100% dan kichraytirmaydi. Excel jadvalida masshtab to'liq shu yerda (yorliq va formula satri joyida qoladi),
 qolgan hujjatlarda 100% dan kichigi shu yerda, kattasi — WebView'ning o'zida. */
var hud=null,ht=0;function say100(k){if(!hud){hud=document.createElement('div');hud.className='zhud';hud.style.cssText='position:fixed;left:50%;top:40%;transform:translateX(-50%);z-index:99;padding:8px 16px;border-radius:18px;background:rgba(20,24,32,.78);color:#fff;font:600 16px sans-serif;pointer-events:none';B.appendChild(hud)}
 hud.textContent=Math.round(k*100)+'%';hud.style.display='block';clearTimeout(ht);ht=setTimeout(function(){hud.style.display='none'},900)}
function xgrid(){return K=='xlsx'&&S.view=='desktop'}
function ztext(){return S.view=='mobile'&&K!='pdf'}
function zget(){return xgrid()?XZ:ztext()?fzk:Z}
function zmin(){if(!xgrid())return ztext()?.5:.3;var s=shs()[curSh()],t=s&&s.querySelector('table.x');return Math.max(.12,Math.min(.3,t&&t.offsetWidth?cw()/t.offsetWidth:.3))}
function zoomTo(k,cx,cy){var o=zget();if(cx===undefined){cx=0;cy=0}
 if(xgrid()){k=Math.max(zmin(),Math.min(4,k));if(Math.abs(k-1)<.04)k=1;var s=shs()[curSh()],h=document.querySelector('.xhead'),y=cy-(h?h.offsetHeight:0),X=s.scrollLeft+cx/o,Y=s.scrollTop+y/o,t=s.querySelector('table.x'),w0=t?t.offsetWidth:1,h0=t?t.offsetHeight:1;XZ=k;sizeSheet();/* chiziqlar 1px dan ingichkalashmaydi — jadval bo'yi aniq mutanosib emas, ulushi bo'yicha topiladi */if(t&&w0&&h0){X*=t.offsetWidth/w0;Y*=t.offsetHeight/h0}s.scrollLeft=X-cx/k;s.scrollTop=Y-y/k;return k}
 k=Math.max(zmin(),Math.min(1,k));if(k>.96)k=1;if(k==o)return k;if(ztext()){fz(k);return k}
 var y0=scrollY+cy;Z=k;if(K=='pptx'){each(document.querySelectorAll('.slide-wrap'),function(w){w.style.width=k==1?'':96*k+'%'});if(window.fit)window.fit()}else fit();scrollTo(scrollX,y0*k/o-cy);return k}
(function(){var g=null;
 function two(e){var a=e.touches[0],b=e.touches[1];return{d:Math.max(1,Math.hypot(a.clientX-b.clientX,a.clientY-b.clientY)),x:(a.clientX+b.clientX)/2,y:(a.clientY+b.clientY)/2}}
 function can(){return K=='docx'||K=='pptx'||K=='xlsx'}
 document.addEventListener('touchstart',function(e){if(g&&g.on)return;g=null;if(e.touches.length!=2||!can()||B.classList.contains('show'))return;var t=two(e);g={d:t.d,x:t.x,y:t.y,z:zget(),on:xgrid(),k:zget()};if(g.on)e.preventDefault()},{passive:false,capture:true});
 document.addEventListener('touchmove',function(e){if(!g||e.touches.length!=2)return;var t=two(e),q=t.d/g.d;
  if(!g.on){var v=window.visualViewport?window.visualViewport.scale:1;if(v<1.02&&(g.z<1||q<1))g.on=true;else{if(q>1)g=null;return}}
  if(e.cancelable)e.preventDefault();e.stopPropagation();
  if(xgrid()){g.k=Math.max(zmin(),Math.min(4,g.z*q));var s=shs()[curSh()],h=document.querySelector('.xhead'),hh=h?h.offsetHeight:0,f=g.k/g.z;document.documentElement.style.overflow='hidden';
   s.style.transformOrigin='0 0';s.style.transform='translate('+(t.x-g.x*f)/g.z+'px,'+(t.y-hh-(g.y-hh)*f)/g.z+'px) scale('+f+')';g.cx=t.x;g.cy=t.y}
  else if(!ztext())g.k=zoomTo(g.z*q,t.x,t.y);else g.k=Math.max(.5,Math.min(1,g.z*q));
  say100(g.k)},{passive:false,capture:true});
 function end(e){if(!g||!g.on){if(!e.touches.length)g=null;return}if(e.touches.length>1)return;var q=g;g=null;
  if(xgrid()){var s=shs()[curSh()];s.style.transform='';document.documentElement.style.overflow='';if(q.cx!==undefined){say100(zoomTo(q.k,q.x,q.y));s.scrollLeft+=(q.x-q.cx)/XZ;s.scrollTop+=(q.y-q.cy)/XZ}}
  else if(ztext())say100(zoomTo(q.k))}
 document.addEventListener('touchend',end,{passive:true,capture:true});document.addEventListener('touchcancel',end,{passive:true,capture:true})})();
var rz=null,lw=0;window.addEventListener('resize',function(){fit();if(K=='pptx'&&window.fit)window.fit()});
if(document.readyState=='complete')init();else window.addEventListener('load',init);
return{init:init,S:S,flow:flow,reflow:reflow,fit:fit,deco:deco,setView:setView,sheet:sheet,at:at,to:to,pos:pos,go:go,toc:toc,say:say,mark:mark,theme:theme,fz:fz,fitw:fitw,zoomTo:zoomTo,prep:prep,pn:pn,curpn:curpn,unprep:unprep,mkPage:mkPage}
})();
"""
