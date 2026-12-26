// node ui.js [page to test, from the tv-remote folder] [screenshot.png]: runs ui.html in Chrome at two phone sizes
const fs=require('fs'),http=require('http'),path=require('path'),os=require('os'),{spawn}=require('child_process');
const root=path.resolve(__dirname,'..'),page='/'+(process.argv[2]||'phone/assets/remote.html');
const chrome=['C:/Program Files/Google/Chrome/Application/chrome.exe',process.env.LOCALAPPDATA+'/Google/Chrome/Application/chrome.exe'].find(p=>fs.existsSync(p));
const server=http.createServer((q,a)=>fs.readFile(path.join(root,decodeURIComponent(q.url.split('?')[0])),(e,d)=>{a.writeHead(e?404:200,{'content-type':'text/html'});a.end(d)})).listen(0,'127.0.0.1',async()=>{
  const u='http://127.0.0.1:'+server.address().port+'/test/ui.html?',tmp=fs.mkdtempSync(path.join(os.tmpdir(),'ui-'));
  const run=(n,q,x)=>new Promise(ok=>{const c=spawn(chrome,['--headless=new','--disable-gpu','--no-first-run','--user-data-dir='+path.join(tmp,n),'--virtual-time-budget=9000',...x,u+q+'src='+page]);let o='';c.stdout.on('data',d=>o+=d);const k=setTimeout(()=>c.kill(),40000);c.on('close',()=>{clearTimeout(k);ok(o)})});
  const jobs=[run('a','',['--dump-dom']),run('b','small&',['--dump-dom'])];
  if(process.argv[3])jobs.push(run('c','',['--window-size=1650,2500','--screenshot='+path.resolve(process.argv[3])]));
  let bad=0;(await Promise.all(jobs)).slice(0,2).forEach((o,i)=>{const t=((o.match(/<pre id="result">([\s\S]*?)<\/pre>/)||[])[1]||'NO RESULT').split('\n'),w=t.filter(l=>!l.startsWith('ok '));bad+=w.length;console.log(['normal phone','small phone'][i]+': '+(t.length-w.length)+' ok',w.join(' | '))});
  console.log(bad?'FAILED':'ALL PASSED');server.close();try{fs.rmSync(tmp,{recursive:true,force:true})}catch{}process.exit(bad?1:0)});
