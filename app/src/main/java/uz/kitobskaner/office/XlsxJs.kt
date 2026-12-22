package uz.kitobskaner.office

/**
 * Excel jadval muharriri (WebView ichida): formula paneli, formula hisoblagich, katak/diapazon
 * tanlash, formatlash, nusxalash/qo'yish, bekor qilish/qaytarish, ko'rinish filtri.
 *
 * Katak holati atributlarda: data-f (asl formula), data-v (asl qiymat), data-nf (yangi formula;
 * "" — formula olib tashlangan), data-nv (yangi qiymat), data-cv/data-cvt (hisoblangan natija),
 * data-fmt (format o'zgarishlari JSON). [cells] bularni [OfficeEditor] uchun yig'adi.
 * Eslatma: Kotlin raw-string ichida bo'lgani uchun dollar belgisi o'rniga \x24 ishlatiladi.
 */
const val XLSX_JS = """
var XL=(function(){
if(document.body.getAttribute('data-kind')!='xlsx')return null;
var cur=null,anchor=null,rng=null,rangeMode=false,undos=[],redos=[],clip=null,before=null,cache={},stack={};
var NF={gen:'General',int:'#,##0',num2:'#,##0.00',pct:'0.00%',cur:'#,##0.00 "so\'m"',date:'dd.mm.yyyy'};
var fin=document.getElementById('fin'),fref=document.getElementById('fref'),fok=document.getElementById('fok');
function names(){var s=document.querySelectorAll('.sheet'),o={};for(var i=0;i<s.length;i++)o[(s[i].getAttribute('data-name')||'').toLowerCase()]=i;return o}
function ci(L){var n=0;L=L.toUpperCase();for(var i=0;i<L.length;i++)n=n*26+(L.charCodeAt(i)-64);return n-1}
function cn(i){var s='';i++;while(i>0){var m=(i-1)%26;s=String.fromCharCode(65+m)+s;i=Math.floor((i-1)/26)}return s}
function td(si,r,c){return document.querySelector('td[data-c="'+si+'|'+cn(c)+(r+1)+'"]')}
function pos(t){var a=t.getAttribute('data-c').split('|'),m=a[1].match(/^([A-Z]+)(\d+)${'$'}/);return{si:+a[0],r:+m[2]-1,c:ci(m[1])}}
function fOf(t){return t.hasAttribute('data-nf')?t.getAttribute('data-nf'):t.getAttribute('data-f')}
function rawOf(t){if(t.hasAttribute('data-nv'))return t.getAttribute('data-nv');if(t.hasAttribute('data-cv'))return t.getAttribute('data-cv');
 if(t.hasAttribute('data-v'))return t.getAttribute('data-v');return t.innerText}
function num(v){if(typeof v=='number')return v;if(typeof v=='boolean')return v?1:0;var s=String(v).replace(/[\s ]/g,'');if(s==='')return 0;
 if(/^-?\d+(\.\d+)?([eE][-+]?\d+)?$/.test(s))return parseFloat(s);if(/^-?\d+,\d+$/.test(s))return parseFloat(s.replace(',','.'));
 if(/^-?\d+(\.\d+)?%$/.test(s))return parseFloat(s)/100;return NaN}
function isNum(v){return typeof v=='number'||(typeof v=='string'&&v.trim()!==''&&!isNaN(num(v)))}
var CUR=null;
function ii(x){if(!x||!x.rng)return x;if(x.vals.length==1)return x.vals[0];if(CUR&&x.r0!=null){if(x.cols==1&&CUR.r>=x.r0&&CUR.r<x.r0+x.rows)return x.vals[CUR.r-x.r0];
 if(x.rows==1&&CUR.c>=x.c0&&CUR.c<x.c0+x.cols)return x.vals[CUR.c-x.c0]}throw 'UNSUP'}
function isArr(t){return t.hasAttribute('data-fa')&&!t.hasAttribute('data-nf')}
function lim(si){var tb=document.querySelector('table.x[data-si="'+si+'"]');return tb?[+tb.getAttribute('data-mr'),+tb.getAttribute('data-mc')]:null}
function N(x){x=ii(x);if(typeof x=='number')return x;if(typeof x=='boolean')return x?1:0;if(x===''||x==null)return 0;
 if(typeof x=='string'&&x.charAt(0)=='#')throw x;var n=num(x);if(isNaN(n))throw '#VALUE!';return n}
function S(x){x=ii(x);if(typeof x=='boolean')return x?'TRUE':'FALSE';if(x==null)return '';return String(x)}
function truthy(x){x=ii(x);if(typeof x=='string'){if(x.toUpperCase()=='TRUE')return true;if(x.toUpperCase()=='FALSE'||x==='')return false;return N(x)!=0}return !!N(x)}
function val(si,r,c){var t=td(si,r,c);if(!t){var L=lim(si);if(L&&(r>L[0]||c>L[1]))throw 'UNSUP';return ''}var key=si+':'+r+':'+c;if(key in cache)return cache[key];var f=isArr(t)?null:fOf(t),v;
 if(f){if(stack[key])throw 'UNSUP';stack[key]=1;var pc=CUR;CUR={r:r,c:c};try{v=evalF(f,si)}finally{delete stack[key];CUR=pc}}
 else{v=rawOf(t);if(t.getAttribute('data-t')=='b'&&!t.hasAttribute('data-nv'))v=(v==='1'||v==='TRUE'||v===true);else if(v==='TRUE')v=true;else if(v==='FALSE')v=false;else if(isNum(v)&&(t.hasAttribute('data-v')||t.hasAttribute('data-nv')||t.hasAttribute('data-cv')))v=num(v)}
 cache[key]=v;return v}
function refv(ref,si){var m=ref.match(/^(?:(?:'([^']+)'|([^!]+))!)?(.+)${'$'}/),sh=m[1]||m[2],s2=si;
 if(sh){var nm=names()[sh.toLowerCase()];if(nm===undefined)throw 'UNSUP';s2=nm}
 var parts=m[3].replace(/\x24/g,'').split(':'),a=parts[0].match(/^([A-Za-z]+)(\d+)${'$'}/);var r0=+a[2]-1,c0=ci(a[1]);
 if(parts.length==1){var v1=val(s2,r0,c0);if(v1===''){var t1=td(s2,r0,c0);if(!t1||(!fOf(t1)&&!t1.hasAttribute('data-v')&&!t1.hasAttribute('data-nv')))return{rng:true,vals:[''],rows:1,cols:1,blank:true}}return v1}var b=parts[1].match(/^([A-Za-z]+)(\d+)${'$'}/),r1=+b[2]-1,c1=ci(b[1]),vals=[];
 if(r1<r0){var t=r0;r0=r1;r1=t}if(c1<c0){t=c0;c0=c1;c1=t}if((r1-r0+1)*(c1-c0+1)>200000)throw '#NUM!';
 for(var r=r0;r<=r1;r++)for(var c=c0;c<=c1;c++)vals.push(val(s2,r,c));return{rng:true,vals:vals,rows:r1-r0+1,cols:c1-c0+1,r0:r0,c0:c0}}
function tok(s){var out=[],i=0,m;while(i<s.length){var ch=s[i],rest=s.slice(i);
 if(/\s/.test(ch)){i++;continue}
 if(ch=='"'){var j=i+1,str='';while(j<s.length){if(s[j]=='"'){if(s[j+1]=='"'){str+='"';j+=2;continue}break}str+=s[j++]}out.push({t:'s',v:str});i=j+1;continue}
 m=rest.match(/^((?:'[^']+'|[A-Za-z_][\w.]*)!)?\x24?[A-Za-z]{1,3}\x24?\d+(?::\x24?[A-Za-z]{1,3}\x24?\d+)?(?![\w(])/);if(m){out.push({t:'r',v:m[0]});i+=m[0].length;continue}
 m=rest.match(/^\d+(\.\d+)?([eE][-+]?\d+)?/);if(m){out.push({t:'n',v:parseFloat(m[0])});i+=m[0].length;continue}
 m=rest.match(/^[A-Za-z_][\w.]*/);if(m){out.push({t:'w',v:m[0].toUpperCase().replace(/^_XLFN\.(_XLWS\.)?/,'')});i+=m[0].length;continue}
 m=rest.match(/^(<>|<=|>=|[-+*\/^&=<>(),;%])/);if(m){out.push({t:'o',v:m[0]});i+=m[0].length;continue}
 throw '#PARSE'}return out}
function compare(a,b,o){a=ii(a);b=ii(b);var x=a,y=b;
 if(typeof a=='string'&&typeof b=='string'){x=a.toLowerCase();y=b.toLowerCase()}else if(isNum(a)&&isNum(b)){x=N(a);y=N(b)}
 switch(o){case'=':return x==y;case'<>':return x!=y;case'<':return x<y;case'>':return x>y;case'<=':return x<=y;default:return x>=y}}
function flat(args){var o=[];for(var i=0;i<args.length;i++){var a=args[i];if(a&&a.rng){for(var j=0;j<a.vals.length;j++)o.push({v:a.vals[j],ref:1})}else o.push({v:a,ref:0})}return o}
function nums(args){var o=[],f=flat(args);for(var i=0;i<f.length;i++){var x=f[i];if(x.ref){if(typeof x.v=='number')o.push(x.v);else if(typeof x.v=='string'&&x.v.charAt(0)=='#')throw x.v}else o.push(N(x.v))}return o}
function crit(c){var s=S(c),m=s.match(/^(<>|<=|>=|=|<|>)?(.*)${'$'}/),op=m[1]||'=',rhs=m[2];
 return function(v){if(isNum(rhs)&&isNum(v))return compare(N(v),N(rhs),op);return compare(S(v),rhs,op)}}
function R(x){return x&&x.rng?x:{rng:true,vals:[x],rows:1,cols:1}}
function at(g,r,c){if(r<0||c<0||r>=g.rows||c>=g.cols)throw '#REF!';return g.vals[r*g.cols+c]}
function eqv(a,b){if(isNum(a)&&isNum(b)&&a!==''&&b!=='')return N(a)==N(b);return S(a).toLowerCase()==S(b).toLowerCase()}
function lt(a,b){if(isNum(a)&&isNum(b))return N(a)<N(b);return S(a).toLowerCase()<S(b).toLowerCase()}
function sameKind(a,b){return (isNum(a)&&a!=='')==(isNum(b)&&b!=='')}
function find1(list,v,mode){var i;v=ii(v);if(v===''||v==null)throw '#N/A';if(mode==0){for(i=0;i<list.length;i++)if(eqv(list[i],v))return i;throw '#N/A'}
 if(mode==1){var lo=0,hi=list.length-1,res=-1;while(lo<=hi){var m=(lo+hi)>>1,x=list[m];if(x===''||!sameKind(x,v)){hi=m-1;continue}if(eqv(x,v)||lt(x,v)){res=m;lo=m+1}else hi=m-1}
  if(res<0)throw '#N/A';return res}
 var best=-1;for(i=0;i<list.length;i++){var y=list[i];if(y===''||!sameKind(y,v))continue;if(eqv(y,v))return i;if(lt(v,y))best=i;else break}if(best<0)throw '#N/A';return best}
function col(g,c){var o=[];for(var r=0;r<g.rows;r++)o.push(at(g,r,c));return o}
function row(g,r){var o=[];for(var c=0;c<g.cols;c++)o.push(at(g,r,c));return o}
var D1904=!!document.querySelector('table.x[data-d1904]');
function serial(y,m,d){y=Math.trunc(y);if(y>=0&&y<1900)y+=1900;if(y<0||y>9999)throw '#NUM!';var s=Math.round((Date.UTC(y,Math.trunc(m)-1,Math.trunc(d))-Date.UTC(1899,11,30))/86400000);if(s<61)s--;if(D1904)s-=1462;if(s<0)throw '#NUM!';return s}
function ymd(x){var n=Math.floor(N(x))+(D1904?1462:0);if(n<0||n>2958465)throw '#NUM!';if(n==0)return[1900,1,0];if(n==60)return[1900,2,29];if(n<60)n++;var d=new Date(Date.UTC(1899,11,30)+n*86400000);return[d.getUTCFullYear(),d.getUTCMonth()+1,d.getUTCDate()]}
function rnd(x,d,mode){var m=Math.pow(10,d),y=+(Math.abs(x)*m).toPrecision(15);y=mode>0?Math.ceil(y):mode<0?Math.floor(y):Math.round(y);return (x<0?-1:1)*y/m}
var MON=['January','February','March','April','May','June','July','August','September','October','November','December'],WD=['Sunday','Monday','Tuesday','Wednesday','Thursday','Friday','Saturday'];
function fmtText(v,code){var c=code.trim();
 var m=c.match(/^(#,##|#,#)?([#0]*)(?:\.([0#]+))?(%?)$/);
 if(m&&(m[2]||m[3]||m[1])){var pct=m[4]?100:1,dec=(m[3]||'').replace(/#/g,'').length,opt=(m[3]||'').length-dec,x=v*pct,neg=x<0;x=rnd(Math.abs(x),dec+opt,0);
  var s=x.toFixed(dec+opt);if(opt){s=s.replace(/0+$/,'');var need=dec;var fr=(s.split('.')[1]||'');while(fr.length<need)fr+='0';s=s.split('.')[0]+(fr?'.'+fr:'')}
  var ip=s.split('.')[0],fp=s.split('.')[1],minInt=(m[2]||'').replace(/#/g,'').length;if(ip=='0'&&minInt==0&&(m[2]||m[1]))ip='';while(ip.length<minInt)ip='0'+ip;
  if(m[1])ip=ip.replace(/\B(?=(\d{3})+(?!\d))/g,',');return (neg&&(ip+(fp||'')).replace(/[0,]/g,'')?'-':'')+ip+(fp!=null&&fp!==''?'.'+fp:'')+(m[4]?'%':'')}
 if(/^[dmyhsDMYHS\/.\-: ,]+(AM\/PM)?$/i.test(c)&&/[dmyhs]/i.test(c)){var p=ymd(v),fr2=v-Math.floor(v),secs=Math.round(fr2*86400),hh=Math.floor(secs/3600),mi=Math.floor(secs%3600/60),ss=secs%60,ap=/AM\/PM/i.test(c);
  var wd=((Math.floor(v)+(D1904?1462:0)+6)%7+7)%7;var toks=c.replace(/AM\/PM/i,'\u0001').match(/(y+|m+|d+|h+|s+|[^ymdhs]+)/gi),out='',lastH=false;
  for(var i=0;i<toks.length;i++){var t=toks[i],lt=t.toLowerCase(),L=t.length,z=function(n,w){n=String(n);while(n.length<w)n='0'+n;return n};
   if(lt[0]=='y')out+=L<=2?z(p[0]%100,2):String(p[0]);
   else if(lt[0]=='m'){var minute=lastH||(toks.slice(i+1).join('').toLowerCase().replace(/[^a-z]/g,'').charAt(0)=='s'&&L<=2);
    if(minute)out+=L>=2?z(mi,2):mi;else out+=L==1?p[1]:L==2?z(p[1],2):L==3?MON[p[1]-1].slice(0,3):MON[p[1]-1]}
   else if(lt[0]=='d')out+=L==1?p[2]:L==2?z(p[2],2):L==3?WD[wd].slice(0,3):WD[wd];
   else if(lt[0]=='h'){var h2=ap?((hh+11)%12+1):hh;out+=L>=2?z(h2,2):h2;lastH=true;continue}
   else if(lt[0]=='s')out+=L>=2?z(ss,2):ss;
   else out+=t.replace('\u0001',hh<12?'AM':'PM');
   if(/[a-z]/i.test(lt[0]))lastH=false}
  return out}
 throw 'UNSUP'}
function multi(a,from){var g=[],k;for(k=from;k+1<a.length;k+=2)g.push({r:R(a[k]).vals,f:crit(a[k+1])});var n=g.length?g[0].r.length:0;
 for(k=0;k<g.length;k++)if(g[k].r.length!=n)throw '#VALUE!';var o=[];for(var i=0;i<n;i++){var ok=true;for(k=0;k<g.length&&ok;k++){var v=g[k].r[i];ok=v!==''&&g[k].f(v)}if(ok)o.push(i)}return o}
function fn2(n,a){var x,i,g,k;switch(n){
 case'VLOOKUP':g=R(a[1]);k=N(a[2])-1;if(k<0)throw '#VALUE!';if(k>=g.cols)throw '#REF!';return at(g,find1(col(g,0),a[0],a.length>3&&!truthy(a[3])?0:1),k);
 case'HLOOKUP':g=R(a[1]);k=N(a[2])-1;if(k<0)throw '#VALUE!';if(k>=g.rows)throw '#REF!';return at(g,k,find1(row(g,0),a[0],a.length>3&&!truthy(a[3])?0:1));
 case'MATCH':g=R(a[1]);if(g.rows>1&&g.cols>1)throw '#N/A';return find1(g.vals,a[0],a.length>2?Math.sign(N(a[2])):1)+1;
 case'INDEX':g=R(a[0]);var r=a.length>1&&a[1]!==''?N(a[1]):0,c=a.length>2&&a[2]!==''?N(a[2]):0;
  if(g.rows==1&&a.length<3){c=r;r=1}if(g.cols==1&&c==0)c=1;if(g.rows==1&&r==0)r=1;if(r<1||c<1)throw '#REF!';return at(g,r-1,c-1);
 case'XLOOKUP':if((a.length>4&&a[4]!==''&&N(a[4])!=0)||(a.length>5&&a[5]!==''&&N(a[5])!=1))throw 'UNSUP';g=R(a[1]);var rv=R(a[2]);try{i=find1(g.vals,a[0],0)}catch(e){if(a.length>3&&a[3]!=='')return a[3];throw e}
  return g.rows==1?(rv.rows==1?rv.vals[i]:at(rv,0,i)):(rv.cols==1?rv.vals[i]:at(rv,i,0));
 case'CHOOSE':k=N(a[0]);if(k<1||k>=a.length)throw '#VALUE!';return a[Math.floor(k)];
 case'SUMIFS':x=R(a[0]).vals;return multi(a,1).reduce(function(s,j){return s+(typeof x[j]=='number'?x[j]:0)},0);
 case'COUNTIFS':return multi(a,0).length;
 case'AVERAGEIFS':x=R(a[0]).vals;g=multi(a,1).filter(function(j){return typeof x[j]=='number'});if(!g.length)throw '#DIV/0!';return g.reduce(function(s,j){return s+x[j]},0)/g.length;
 case'MAXIFS':case'MINIFS':x=R(a[0]).vals;g=multi(a,1).filter(function(j){return typeof x[j]=='number'}).map(function(j){return x[j]});if(!g.length)return 0;return n=='MAXIFS'?Math.max.apply(null,g):Math.min.apply(null,g);
 case'SUMPRODUCT':if(a.some(function(v){return !(v&&v.rng)}))throw 'UNSUP';g=a.map(function(v){return R(v).vals});for(k=1;k<g.length;k++)if(g[k].length!=g[0].length)throw '#VALUE!';x=0;
  for(i=0;i<g[0].length;i++){var pr=1;for(k=0;k<g.length;k++)pr*=typeof g[k][i]=='number'?g[k][i]:0;x+=pr}return x;
 case'PRODUCT':x=nums(a);return x.length?x.reduce(function(s,v){return s*v},1):0;
 case'MEDIAN':x=nums(a).sort(function(p,q){return p-q});if(!x.length)throw '#NUM!';k=x.length>>1;return x.length%2?x[k]:(x[k-1]+x[k])/2;
 case'LARGE':case'SMALL':x=nums([a[0]]).sort(function(p,q){return n=='LARGE'?q-p:p-q});k=N(a[1]);if(k<1||k>x.length)throw '#NUM!';return x[Math.floor(k)-1];
 case'RANK':case'RANK.EQ':x=nums([a[1]]);var v0=N(a[0]),asc=a.length>2&&truthy(a[2]);if(x.indexOf(v0)<0)throw '#N/A';return 1+x.filter(function(v){return asc?v<v0:v>v0}).length;
 case'SIGN':return Math.sign(N(a[0]));case'EXP':return Math.exp(N(a[0]));
 case'LN':x=N(a[0]);if(x<=0)throw '#NUM!';return Math.log(x);
 case'LOG10':x=N(a[0]);if(x<=0)throw '#NUM!';return Math.log(x)/Math.LN10;
 case'LOG':x=N(a[0]);k=a.length>1?N(a[1]):10;if(x<=0||k<=0||k==1)throw '#NUM!';return Math.log(x)/Math.log(k);
 case'CEILING':case'CEILING.MATH':if(a.length>2)throw 'UNSUP';x=N(a[0]);k=a.length>1?N(a[1]):1;if(k==0||x==0)return 0;if(n=='CEILING'&&x>0&&k<0)throw '#NUM!';return rnd(Math.ceil(+(x/k).toPrecision(15))*k,10,0);
 case'FLOOR':case'FLOOR.MATH':if(a.length>2)throw 'UNSUP';x=N(a[0]);k=a.length>1?N(a[1]):1;if(x==0)return 0;if(k==0)throw '#DIV/0!';if(n=='FLOOR'&&x>0&&k<0)throw '#NUM!';return rnd(Math.floor(+(x/k).toPrecision(15))*k,10,0);
 case'TRUNC':k=Math.pow(10,a.length>1?N(a[1]):0);return Math.trunc(N(a[0])*k)/k;
 case'TODAY':x=new Date();return serial(x.getFullYear(),x.getMonth()+1,x.getDate());
 case'NOW':x=new Date();return serial(x.getFullYear(),x.getMonth()+1,x.getDate())+(x.getHours()*3600+x.getMinutes()*60+x.getSeconds())/86400;
 case'DATE':return serial(N(a[0]),N(a[1]),N(a[2]));
 case'YEAR':return ymd(a[0])[0];case'MONTH':return ymd(a[0])[1];case'DAY':return ymd(a[0])[2];
 case'WEEKDAY':ymd(a[0]);k=((Math.floor(N(a[0]))+(D1904?1462:0)+6)%7+7)%7;x=a.length>1?N(a[1]):1;if(x!=1&&x!=2&&x!=3)throw 'UNSUP';return x==2?(k+6)%7+1:x==3?(k+6)%7:k+1;
 case'DAYS':return Math.floor(N(a[0]))-Math.floor(N(a[1]));
 case'EOMONTH':x=ymd(a[0]);return serial(x[0],x[1]+1+Math.trunc(N(a[1])),0);
 case'EDATE':x=ymd(a[0]);k=x[1]-1+Math.trunc(N(a[1]));var dd=new Date(Date.UTC(x[0],k+1,0)).getUTCDate();return serial(x[0],k+1,Math.min(x[2],dd));
 case'SUBSTITUTE':x=S(a[0]);var o1=S(a[1]),n1=S(a[2]);if(a.length>3){k=Math.floor(N(a[3]));if(k<1)throw '#VALUE!'}if(!o1)return x;if(a.length>3){var idx=-1;for(i=0;i<k;i++){idx=x.indexOf(o1,idx+1);if(idx<0)return x}return x.substring(0,idx)+n1+x.substring(idx+o1.length)}return x.split(o1).join(n1);
 case'FIND':case'SEARCH':var hay=S(a[1]),nd=S(a[0]);k=a.length>2?N(a[2]):1;if(n=='SEARCH'){hay=hay.toLowerCase();nd=nd.toLowerCase()}i=hay.indexOf(nd,k-1);if(i<0||k<1)throw '#VALUE!';return i+1;
 case'REPT':k=N(a[1]);if(k<0)throw '#VALUE!';return S(a[0]).repeat(Math.floor(k));
 case'PROPER':return S(a[0]).toLowerCase().replace(/(^|[^a-z\u00C0-\u024F\u0400-\u04FF'])([a-z\u00C0-\u024F\u0400-\u04FF])/g,function(m0,p1,p2){return p1+p2.toUpperCase()});
 case'EXACT':return S(a[0])===S(a[1]);
 case'VALUE':x=ii(a[0]);if(typeof x=='number')return x;x=S(x).trim().replace(/\s/g,'').replace(/^[\x24\u20ac\u00a3]|[\x24\u20ac\u00a3]\x24/g,'');if(/^-?\d{1,3}(,\d{3})+(\.\d+)?\x24/.test(x))x=x.replace(/,/g,'');if(!isNum(x))throw '#VALUE!';return num(x);
 case'TEXT':x=ii(a[0]);if(S(a[1]).indexOf(';')>=0||/[@"\\\[]/.test(S(a[1])))throw 'UNSUP';if(typeof x=='boolean'||x===''||(typeof x=='string'&&!isNum(x)))return S(x);return fmtText(N(x),S(a[1]));
 case'TEXTJOIN':var del=S(a[0]),ign=truthy(a[1]);return flat(a.slice(2)).map(function(o){return S(o.v)}).filter(function(v){return !ign||v!==''}).join(del);
 case'ISBLANK':return ii(a[0])==='';
 case'ISNUMBER':x=ii(a[0]);return typeof x=='number';
 case'ISTEXT':x=ii(a[0]);return typeof x=='string'&&x!==''&&x.charAt(0)!='#';
 case'ISEVEN':return Math.floor(Math.abs(N(a[0])))%2==0;case'ISODD':return Math.floor(Math.abs(N(a[0])))%2==1;
 case'NA':throw '#N/A';
 case'XOR':return flat(a).filter(function(o){return truthy(o.v)}).length%2==1;
 default:throw 'UNSUP'}}
function fn(n,a){var x,i,f;switch(n){
 case'SUM':return nums(a).reduce(function(s,v){return s+v},0);
 case'AVERAGE':x=nums(a);if(!x.length)throw '#DIV/0!';return x.reduce(function(s,v){return s+v},0)/x.length;
 case'MIN':x=nums(a);return x.length?Math.min.apply(null,x):0;
 case'MAX':x=nums(a);return x.length?Math.max.apply(null,x):0;
 case'COUNT':return flat(a).filter(function(o){return typeof o.v=='number'||(!o.ref&&isNum(o.v))}).length;
 case'COUNTA':return flat(a).filter(function(o){return o.v!==''&&o.v!=null}).length;
 case'COUNTBLANK':return flat(a).filter(function(o){return o.v===''||o.v==null}).length;
 case'IF':return truthy(a[0])?(a.length>1?a[1]:true):(a.length>2?a[2]:false);
 case'IFERROR':return a[0];
 case'AND':case'OR':x=flat(a).filter(function(o){return !(o.ref&&(o.v===''||(typeof o.v=='string'&&o.v.charAt(0)!='#')))});if(!x.length)throw '#VALUE!';
  return n=='AND'?x.every(function(o){return truthy(o.v)}):x.some(function(o){return truthy(o.v)});
 case'NOT':return !truthy(a[0]);
 case'ROUND':return rnd(N(a[0]),a.length>1?Math.trunc(N(a[1])):0,0);
 case'ROUNDUP':return rnd(N(a[0]),a.length>1?Math.trunc(N(a[1])):0,1);
 case'ROUNDDOWN':return rnd(N(a[0]),a.length>1?Math.trunc(N(a[1])):0,-1);
 case'ABS':return Math.abs(N(a[0]));case'SQRT':x=N(a[0]);if(x<0)throw '#NUM!';return Math.sqrt(x);
 case'INT':return Math.floor(N(a[0]));case'MOD':x=N(a[1]);if(x==0)throw '#DIV/0!';return N(a[0])-x*Math.floor(N(a[0])/x);
 case'POWER':return Math.pow(N(a[0]),N(a[1]));case'PI':return Math.PI;
 case'CONCATENATE':case'CONCAT':return flat(a).map(function(o){return S(o.v)}).join('');
 case'LEN':return S(a[0]).length;case'UPPER':return S(a[0]).toUpperCase();case'LOWER':return S(a[0]).toLowerCase();
 case'TRIM':return S(a[0]).trim().replace(/\s+/g,' ');
 case'LEFT':x=a.length>1?Math.floor(N(a[1])):1;if(x<0)throw '#VALUE!';return S(a[0]).substring(0,x);
 case'RIGHT':x=S(a[0]);i=a.length>1?Math.floor(N(a[1])):1;if(i<0)throw '#VALUE!';return i>=x.length?x:x.substring(x.length-i);
 case'MID':i=Math.floor(N(a[1]));x=Math.floor(N(a[2]));if(i<1||x<0)throw '#VALUE!';return S(a[0]).substr(i-1,x);
 case'SUMIF':f=crit(a[1]);x=a[0].rng?a[0].vals:[a[0]];var sv=a.length>2&&a[2].rng?a[2].vals:x,s2=0;
  for(i=0;i<x.length;i++)if(f(x[i])&&isNum(sv[i]))s2+=N(sv[i]);return s2;
 case'COUNTIF':f=crit(a[1]);x=a[0].rng?a[0].vals:[a[0]];return x.filter(function(v){return v!==''&&f(v)}).length;
 case'AVERAGEIF':f=crit(a[1]);x=a[0].rng?a[0].vals:[a[0]];var av=a.length>2&&a[2].rng?a[2].vals:x,t=0,k=0;
  for(i=0;i<x.length;i++)if(f(x[i])&&isNum(av[i])){t+=N(av[i]);k++}if(!k)throw '#DIV/0!';return t/k;
 default:return fn2(n,a)}}
var CATCH={},LAZY={IF:1,IFERROR:1,IFNA:1,ISERROR:1,ISERR:1,ISNA:1,CHOOSE:1,IFS:1};
function evalF(f,si){var T=tok(f),p=0;
 function eat(v){var t=T[p];if(t&&t.t=='o'&&t.v==v){p++;return true}return false}
 function isOp(re){return T[p]&&T[p].t=='o'&&re.test(T[p].v)}
 function cmp(){var a=cat();while(isOp(/^(=|<>|<=|>=|<|>)${'$'}/)){var o=T[p++].v;a=compare(a,cat(),o)}return a}
 function cat(){var a=add();while(eat('&'))a=S(a)+S(add());return a}
 function add(){var a=mul();while(isOp(/^[-+]${'$'}/)){var o=T[p++].v,b=mul();a=o=='+'?N(a)+N(b):N(a)-N(b)}return a}
 function mul(){var a=pw();while(isOp(/^[*\/]${'$'}/)){var o=T[p++].v,b=pw();if(o=='/'){if(N(b)==0)throw '#DIV/0!';a=N(a)/N(b)}else a=N(a)*N(b)}return a}
 function pw(){var a=un();while(eat('^'))a=Math.pow(N(a),N(un()));return a}
 function un(){if(eat('-'))return -N(un());if(eat('+'))return N(un());return post()}
 function post(){var a=prim();while(eat('%'))a=N(a)/100;return a}
 function prim(){var t=T[p++];if(!t)throw '#PARSE';if(t.t=='n'||t.t=='s')return t.v;if(t.t=='r'){var rv=refv(t.v,si);return rv&&rv.rng?rv:{rng:true,vals:[rv],rows:1,cols:1}}
  if(t.t=='o'&&t.v=='('){var v=cmp();if(!eat(')'))throw '#PARSE';return v}
  if(t.t=='w'){if(t.v=='TRUE')return true;if(t.v=='FALSE')return false;
   if(eat('(')){if(LAZY[t.v])return lazy(t.v);var args=[];if(!eat(')')){do{if(T[p]&&T[p].t=='o'&&(T[p].v==','||T[p].v==';'||T[p].v==')'))args.push('');else
     if(CATCH[t.v]&&args.length==0){try{args.push(cmp())}catch(e){if(e=='UNSUP'||e=='#PARSE')throw e;args.push({err:e})}}else args.push(cmp())}while(eat(',')||eat(';'));
    if(!eat(')'))throw '#PARSE'}
    if(CATCH[t.v]){var e0=args[0]&&args[0].err;switch(t.v){case'IFERROR':return e0?(args.length>1?args[1]:''):args[0];
     case'IFNA':return e0=='#N/A'?(args.length>1?args[1]:''):(e0?(function(){throw e0})():args[0]);
     case'ISERROR':return !!e0;case'ISERR':return !!e0&&e0!='#N/A';case'ISNA':return e0=='#N/A'}}
    return fn(t.v,args)}
   throw 'UNSUP'}
  throw '#PARSE'}
 function skipArg(){var d=0;while(p<T.length){var q=T[p];if(q.t=='o'){if(q.v=='(')d++;else if(q.v==')'){if(d==0)return;d--}else if((q.v==','||q.v==';')&&d==0)return}p++}}
 function lazy(name){var st=[];if(!eat(')')){do{st.push(p);skipArg()}while(eat(',')||eat(';'));if(!eat(')'))throw '#PARSE'}var end=p;
  function empty(i){var q=T[st[i]];return !q||(q.t=='o'&&(q.v==','||q.v==';'||q.v==')'))}
  function arg(i){if(i>=st.length)return undefined;if(empty(i))return '';var sv=p;p=st[i];try{return cmp()}finally{p=sv}}
  function arg0(i){return empty(i)?0:arg(i)}
  function tryArg(i){try{return{v:arg(i)}}catch(e){if(e=='UNSUP'||e=='#PARSE')throw e;return{e:e}}}
  var r,k;p=end;
  switch(name){
   case'IF':if(!st.length)throw '#PARSE';return truthy(arg(0))?(st.length>1?arg0(1):true):(st.length>2?arg0(2):false);
   case'IFERROR':r=tryArg(0);if(r.e===undefined&&!(typeof ii(r.v)=='string'&&/^#(N\/A|VALUE!|REF!|DIV\/0!|NUM!|NAME\?|NULL!)/.test(ii(r.v))))return r.v;return st.length>1?arg(1):'';
   case'IFNA':r=tryArg(0);if(r.e===undefined)return r.v;if(r.e=='#N/A')return st.length>1?arg(1):'';throw r.e;
   case'ISERROR':r=tryArg(0);return r.e!==undefined||(typeof ii(r.v)=='string'&&String(ii(r.v)).charAt(0)=='#'&&/^#(N\/A|VALUE!|REF!|DIV\/0!|NUM!|NAME\?|NULL!)/.test(ii(r.v)));
   case'ISERR':r=tryArg(0);return r.e!==undefined&&r.e!='#N/A';
   case'ISNA':r=tryArg(0);return r.e=='#N/A'||ii(r.v)=='#N/A';
   case'CHOOSE':k=Math.floor(N(arg(0)));if(k<1||k>=st.length)throw '#VALUE!';return arg(k);
   case'IFS':for(k=0;k+1<st.length;k+=2)if(truthy(arg(k)))return arg0(k+1);throw '#N/A'}
  throw 'UNSUP'}
 var v=cmp();if(p<T.length)throw '#PARSE';if(v&&v.rng){var bl=v.blank;v=ii(v);if(v===''&&bl)v=0}return v}
function grp(n,dec){var s=Math.abs(n).toFixed(dec),parts=s.split('.');parts[0]=parts[0].replace(/\B(?=(\d{3})+(?!\d))/g,' ');return (n<0?'-':'')+parts.join('.')}
function fmtNum(v,code){if(!code||/^general$/i.test(code)){if(Number.isInteger(v))return String(v);return String(parseFloat(v.toPrecision(10)))}
 var c=code.replace(/"[^"]*"/g,'');
 if(/[dy]/i.test(c)&&!/0/.test(c)){var d=new Date(Date.UTC(1899,11,30)+Math.round((v+(D1904?1462:0))*86400000));
  function z(x){return x<10?'0'+x:x}return z(d.getUTCDate())+'.'+z(d.getUTCMonth()+1)+'.'+d.getUTCFullYear()}
 var dec=(c.split('.')[1]||'').replace(/[^0#]/g,'').replace(/#/g,'').length;
 if(c.indexOf('%')>=0)return grp(v*100,dec).replace(/ /g,'')+'%';
 var s=c.indexOf(',')>=0?grp(v,dec):Math.abs(v).toFixed(dec)*(v<0?-1:1)+'';if(c.indexOf(',')<0)s=v.toFixed(dec);
 var lit=code.match(/"([^"]*)"/);return lit?s+' '+lit[1]:s}
function codeOf(t){var fm=t.getAttribute('data-fmt');if(fm){try{var o=JSON.parse(fm);if(o.nf)return NF[o.nf]}catch(e){}}return t.getAttribute('data-nfmt')}
function show(t,v){if(typeof v=='number')return fmtNum(v,codeOf(t));if(typeof v=='boolean')return v?'TRUE':'FALSE';return v==null?'':String(v)}
function recalc(){cache={};var ts=document.querySelectorAll('td[data-f],td[data-nf]');for(var i=0;i<ts.length;i++){var t=ts[i],f=fOf(t);if(!f||isArr(t))continue;
 var p=pos(t),v;try{v=val(p.si,p.r,p.c)}catch(e){if(e=='UNSUP'||e=='#PARSE'){if(t.hasAttribute('data-nf')){t.removeAttribute('data-cv');if(t!==document.activeElement)t.innerText='='+f}continue}v=String(e)}
 t.setAttribute('data-cv',typeof v=='boolean'?(v?'1':'0'):String(v));t.setAttribute('data-cvt',typeof v=='number'?'n':typeof v=='boolean'?'b':(String(v).charAt(0)=='#'?'e':'s'));
 if(t!==document.activeElement)t.innerText=show(t,v)}}
/* Natijasi faylda saqlanmagan formulalar (boshqa dasturlar yaratgan fayllar) ochilishda hisoblab ko'rsatiladi. */
function calcEmpty(){cache={};var ts=document.querySelectorAll('td[data-f]');for(var i=0;i<ts.length;i++){var t=ts[i];if(t.textContent||t.hasAttribute('data-v')||isArr(t))continue;var f=fOf(t);if(!f)continue;var p=pos(t);try{t.textContent=show(t,val(p.si,p.r,p.c));if(!t.style.textAlign)t.style.textAlign='right'}catch(e){t.textContent=typeof e=='string'&&e!='UNSUP'&&e.charAt(0)=='#'&&e!='#PARSE'?e:'='+f}}}
try{calcEmpty()}catch(e){}
function snap(t){var a={};['data-nf','data-nv','data-fmt','data-cv','data-cvt','style'].forEach(function(k){a[k]=t.getAttribute(k)});return{t:t,html:t.innerHTML,a:a}}
function restore(s){s.t.innerHTML=s.html;for(var k in s.a){if(s.a[k]==null)s.t.removeAttribute(k);else s.t.setAttribute(k,s.a[k])}}
function record(ts){undos.push(ts.map(snap));if(undos.length>200)undos.shift();redos=[]}
function undo(){var u=undos.pop();if(!u)return;redos.push(u.map(function(s){return snap(s.t)}));u.forEach(restore);recalc();sync()}
function redo(){var u=redos.pop();if(!u)return;undos.push(u.map(function(s){return snap(s.t)}));u.forEach(restore);recalc();sync()}
function seen(t){if(before&&before.t===t)before.shown=t.innerText}
function setText(t,text){text=text==null?'':String(text);if(text.charAt(0)=='='&&text.length>1){t.setAttribute('data-nf',text.substring(1).trim());t.removeAttribute('data-nv')}
 else{t.setAttribute('data-nf','');t.setAttribute('data-nv',text);t.removeAttribute('data-cv');t.removeAttribute('data-cvt');
  t.innerText=isNum(text)&&codeOf(t)?fmtNum(num(text),codeOf(t)):text}seen(t)}
function commit(t,text,noRec){if(!t)return;if(!noRec)record([t]);setText(t,text);recalc();sync()}
function sel(){if(rng){var o=[];for(var r=rng.r0;r<=rng.r1;r++)for(var c=rng.c0;c<=rng.c1;c++){var t=td(rng.si,r,c);if(t)o.push(t)}return o}return cur?[cur]:[]}
function paint(){var x=document.querySelectorAll('td.crng,td.csel');for(var i=0;i<x.length;i++)x[i].classList.remove('crng','csel');
 if(cur)cur.classList.add('csel');if(rng)sel().forEach(function(t){t.classList.add('crng')})}
function rngRef(){if(!rng)return cur?cur.getAttribute('data-c').split('|')[1]:'';return cn(rng.c0)+(rng.r0+1)+':'+cn(rng.c1)+(rng.r1+1)}
function sync(){if(!cur){fref.textContent='';fin.value='';return}var f=fOf(cur);fref.textContent=rngRef();
 if(document.activeElement!==fin)fin.value=f?'='+f:(cur.hasAttribute('data-nv')?cur.getAttribute('data-nv'):cur.innerText)}
function pick(t){cur=t;var p=pos(t);
 if(rangeMode){if(!anchor||anchor.si!=p.si)anchor=p;rng={si:p.si,r0:Math.min(anchor.r,p.r),c0:Math.min(anchor.c,p.c),r1:Math.max(anchor.r,p.r),c1:Math.max(anchor.c,p.c)}}
 else{anchor=p;rng=null}paint();sync()}
document.addEventListener('focusin',function(e){var t=e.target.closest&&e.target.closest('td[data-c]');if(!t||rangeMode)return;pick(t);
 before={t:t,text:t.innerText,s:snap(t)};var f=fOf(t);if(f)t.innerText='='+f;before.shown=t.innerText})
document.addEventListener('focusout',function(e){var t=e.target.closest&&e.target.closest('td[data-c]');if(!t||!before||before.t!==t)return;var b=before;before=null;
 var txt=t.innerText.replace(/\u00a0/g,' ').trim();
 if(txt==b.shown.replace(/\u00a0/g,' ').trim()){if(fOf(t))recalc();return}
 undos.push([b.s]);redos=[];setText(t,txt);recalc();sync()})
document.addEventListener('click',function(e){var t=e.target.closest&&e.target.closest('td[data-c]');if(!t)return;if(rangeMode){pick(t);e.preventDefault()}})
document.addEventListener('keydown',function(e){if(e.key=='Enter'&&e.target.closest&&e.target.closest('td[data-c]')){e.preventDefault();var t=e.target.closest('td[data-c]'),p=pos(t),n=td(p.si,p.r+1,p.c);t.blur();if(n)n.focus()}})
function fromBar(){if(!cur)return;var t=cur;commit(t,fin.value);var p=pos(t),n=td(p.si,p.r+1,p.c);if(n){pick(n);if(!rangeMode)n.focus()}}
if(fin){fin.addEventListener('keydown',function(e){if(e.key=='Enter'){e.preventDefault();fromBar()}});fok.addEventListener('click',fromBar)}
function range(on){rangeMode=on;anchor=null;if(on)rng=null;var ts=document.querySelectorAll('td[data-c]');var ed=document.body.classList.contains('editing');
 for(var i=0;i<ts.length;i++)ts[i].contentEditable=(ed&&!on)?'true':'false';if(on&&document.activeElement)document.activeElement.blur();if(!on){rng=null;paint();sync()}}
function applyFmt(t,o){var fm={};try{fm=JSON.parse(t.getAttribute('data-fmt')||'{}')}catch(e){}for(var k in o)fm[k]=o[k];t.setAttribute('data-fmt',JSON.stringify(fm));
 var st=t.style;if('b' in fm)st.fontWeight=fm.b?'bold':'normal';if('i' in fm)st.fontStyle=fm.i?'italic':'normal';if(fm.c)st.color=fm.c;
 if(fm.bg)st.background=fm.bg=='none'?'#fff':fm.bg;if(fm.al)st.textAlign=fm.al;if('bd' in fm)st.border=fm.bd?'1px solid #444':'';
 if(fm.nf){var r=rawOf(t);if(isNum(r))t.innerText=fmtNum(num(r),NF[fm.nf])}seen(t)}
function fmt(o){var ts=sel();if(!ts.length)return false;record(ts);ts.forEach(function(t){applyFmt(t,o)});return true}
function toggle(k){var ts=sel();if(!ts.length)return false;var fm={};try{fm=JSON.parse(ts[0].getAttribute('data-fmt')||'{}')}catch(e){}
 var on=k in fm?!fm[k]:!(k=='b'?parseInt(getComputedStyle(ts[0]).fontWeight)>=600:getComputedStyle(ts[0]).fontStyle=='italic');var o={};o[k]=on;return fmt(o)}
function clear(){var ts=sel();if(!ts.length)return;record(ts);ts.forEach(function(t){setText(t,'')});recalc();sync()}
function translate(f,dr,dc){return f.replace(/("(?:[^"]|"")*")|((?:'[^']+'|[A-Za-z_][\w.]*)!)?(\x24?)([A-Za-z]{1,3})(\x24?)(\d+)(?![\w(])/g,
 function(m,str,pre,ca,col,ra,row,off,all){if(str)return m;var prev=all.charAt(off-1);if(off>0&&/[\w.]/.test(prev))return m;
  var c2=ca?col:cn(Math.max(0,ci(col)+dc)),r2=ra?row:Math.max(1,+row+dr);return (pre||'')+ca+c2+ra+r2})}
function copy(){var ts=sel();if(!ts.length)return 0;var p0=pos(ts[0]),items=[];
 ts.forEach(function(t){var p=pos(t),f=fOf(t);items.push({dr:p.r-p0.r,dc:p.c-p0.c,f:f||null,v:f?null:(t.hasAttribute('data-nv')?t.getAttribute('data-nv'):(t.hasAttribute('data-v')?t.getAttribute('data-v'):t.innerText)),fmt:t.getAttribute('data-fmt')})});
 clip={r:p0.r,c:p0.c,items:items};return items.length}
function paste(){if(!clip||!cur)return 0;var p=pos(cur),ts=[],todo=[];clip.items.forEach(function(it){var t=td(p.si,p.r+it.dr,p.c+it.dc);if(t){ts.push(t);todo.push([t,it])}});
 record(ts);todo.forEach(function(x){var t=x[0],it=x[1];setText(t,it.f?'='+translate(it.f,p.r-clip.r,p.c-clip.c):it.v);if(it.fmt){try{applyFmt(t,JSON.parse(it.fmt))}catch(e){}}});recalc();sync();return todo.length}
function fill(dir){if(!rng)return 0;var down=dir!='right',ts=[],todo=[],r,c;
 if(down){if(rng.r1<=rng.r0)return 0;for(c=rng.c0;c<=rng.c1;c++){var src=td(rng.si,rng.r0,c);if(!src)continue;for(r=rng.r0+1;r<=rng.r1;r++){var t=td(rng.si,r,c);if(t){ts.push(t);todo.push([t,src,r-rng.r0,0])}}}}
 else{if(rng.c1<=rng.c0)return 0;for(r=rng.r0;r<=rng.r1;r++){var s2=td(rng.si,r,rng.c0);if(!s2)continue;for(c=rng.c0+1;c<=rng.c1;c++){var t2=td(rng.si,r,c);if(t2){ts.push(t2);todo.push([t2,s2,0,c-rng.c0])}}}}
 if(!ts.length)return 0;record(ts);
 todo.forEach(function(x){var t=x[0],src=x[1],f=fOf(src);setText(t,f?'='+translate(f,x[2],x[3]):(src.hasAttribute('data-nv')?src.getAttribute('data-nv'):(src.hasAttribute('data-v')?src.getAttribute('data-v'):src.innerText)));
  var fm=src.getAttribute('data-fmt');if(fm){try{applyFmt(t,JSON.parse(fm))}catch(e){}}});recalc();sync();return ts.length}
function autoFn(name){var ts=sel();if(name=='TODAY'||name=='NOW'){if(!cur)return false;commit(cur,'='+name+'()');return true}
 if(rng&&ts.length>1&&/^(SUM|AVERAGE|MIN|MAX|COUNT|COUNTA|PRODUCT|MEDIAN)$/.test(name)){var target=td(rng.si,rng.r1+1,rng.c0);if(rng.c1>rng.c0&&rng.r1==rng.r0)target=td(rng.si,rng.r0,rng.c1+1);
  if(target){var ref=cn(rng.c0)+(rng.r0+1)+':'+cn(rng.c1)+(rng.r1+1);commit(target,'='+name+'('+ref+')');range(false);pick(target);return true}}
 if(cur){fin.value='='+name+'(';fin.focus();return true}return false}
function curSheet(){var s=document.querySelectorAll('.sheet');for(var i=0;i<s.length;i++)if(s[i].style.display!='none')return i;return 0}
function selInfo(){if(rng)return JSON.stringify(rng);if(cur){var p=pos(cur);return JSON.stringify({si:p.si,r0:p.r,c0:p.c,r1:p.r,c1:p.c})}
 return JSON.stringify({si:curSheet(),r0:-1,c0:-1,r1:-1,c1:-1})}
function filter(col,text){var sh=document.querySelectorAll('.sheet')[curSheet()],rows=sh.querySelectorAll('table.x tr'),n=0;text=(text||'').toLowerCase();
 for(var i=2;i<rows.length;i++){var c=rows[i].cells[col+1],ok=!text||(c&&c.innerText.toLowerCase().indexOf(text)>=0);rows[i].style.display=ok?'':'none';if(ok&&text)n++}return n}
function differs(t){var a=t.getAttribute('data-cv'),b=t.getAttribute('data-v');if(b==null)return true;if(isNum(a)&&isNum(b))return Math.abs(num(a)-num(b))>1e-9*Math.max(1,Math.abs(num(b)));return a!=b}
function cells(){var out=[],ts=document.querySelectorAll('td[data-c]');for(var i=0;i<ts.length;i++){var t=ts[i],o=null,c=t.getAttribute('data-c');
 if(t.hasAttribute('data-nf')){var nf=t.getAttribute('data-nf');o={c:c};if(nf){o.f=nf;o.v=t.getAttribute('data-cv')||'';o.vt=t.hasAttribute('data-cv')?(t.getAttribute('data-cvt')||'s'):'x'}
  else o.v=t.getAttribute('data-nv')||''}
 else if(t.hasAttribute('data-cv')&&(t.hasAttribute('data-f')||t.hasAttribute('data-sf'))&&differs(t)){o={c:c,keepf:1,v:t.getAttribute('data-cv'),vt:t.getAttribute('data-cvt')||'s'}}
 if(t.hasAttribute('data-fmt')){o=o||{c:c};try{o.fmt=JSON.parse(t.getAttribute('data-fmt'))}catch(e){}}
 if(o)out.push(o)}return out}
function touched(t){var f=fOf(t);record([t]);setText(t,t.innerText);recalc()}
return{cells:cells,undo:undo,redo:redo,commit:function(text){commit(cur,text)},range:range,fmt:function(o){return fmt(o)},toggle:toggle,clear:clear,copy:copy,paste:paste,fill:fill,
 autoFn:autoFn,selInfo:selInfo,curSheet:curSheet,filter:filter,touched:touched,recalc:recalc,translate:translate,evalF:evalF}
})();
"""
