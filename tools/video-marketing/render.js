const { chromium } = require('/home/sandbox/shot/node_modules/playwright-core'); const fs=require('fs');
const T=JSON.parse(fs.readFileSync('timing.json'));
(async()=>{ const b=await chromium.launch({executablePath:'/usr/bin/google-chrome',args:['--no-sandbox','--allow-file-access-from-files']});
const p=await b.newPage({viewport:{width:1280,height:720}}); await p.goto('file:///home/sandbox/vid2/page.html');
await p.evaluate(()=>document.fonts.ready); await p.waitForTimeout(800);
let only=null; if(process.argv[2]){const [a,c]=process.argv[2].split('-').map(Number); only=[];for(let i=a;i<=c;i++)only.push(i);} const fps=25; const N=Math.round(T.total*fps);
const frames=only||[...Array(N).keys()];
for(const i of frames){ await p.evaluate(t=>{document.getAnimations().forEach(a=>{a.pause();a.currentTime=t*1000})},i/fps);
 await p.screenshot({path:`f/${String(i).padStart(4,'0')}.jpg`,type:'jpeg',quality:90}); if(i%100==0)console.log(i); }
await b.close();})();
