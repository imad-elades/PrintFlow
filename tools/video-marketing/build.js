const fs=require('fs'); const T=JSON.parse(fs.readFileSync('timing.json'));
const P='file:///home/sandbox/pf/printflow/frontend/web/src/assets/products/';
const FN='file:///home/sandbox/pf/printflow/frontend/web/node_modules/@fontsource-variable/';
const ls=T.ls, tot=T.total;
const B=ls.map((x,i)=>i==0?0:x-0.3); const E=B.map((_,i)=>i<B.length-1?B[i+1]:tot);
const EZ='cubic-bezier(.2,.8,.2,1)';
const an=(n,at,d=0.7,ez=EZ)=>`animation:${n} ${d}s ${ez} ${at.toFixed(2)}s both`;
const cap=['Votre marque mérite d\u2019être portée.','Un logo. Une idée. Une équipe qui y croit.','Avec PrintFlow, vous créez en quelques clics, et vous voyez le résultat avant de commander.','Tee-shirts, sweats, casquettes, tenues d\u2019équipe. Imprimés avec soin, dans notre atelier connecté.','Chaque commande est suivie, de la validation de votre visuel jusqu\u2019à la livraison.','Payez simplement : carte, YouCan Pay, PayPal, ou à la livraison.','Que vous soyez un club, une entreprise ou un créateur, PrintFlow s\u2019adapte à vous.','PrintFlow. Imprimez vos idées.'];
const logo=(s=44,c='#e8590c')=>`<svg viewBox="0 0 24 24" width="${s}" height="${s}" fill="none" stroke="${c}" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="3" width="16" height="7" rx="1.5"/><path d="M7 10v4h10v-4"/><rect x="7" y="14" width="10" height="7" rx="1"/></svg>`;
const sc=[];
// S1
{const b=ls[0]; const words=['Votre','marque','mérite','d\u2019être','<em>portée.</em>'];
sc.push(`<div class="scene dark">
 <div class="glow" style="right:-160px;top:-120px;${an('pop',b,1.2)}"></div>
 <div style="position:absolute;left:84px;top:150px;width:700px"><div class="eyebrow" style="${an('up',b,.6)}">PrintFlow</div>
 <h1 style="font-size:104px">${words.map((w,i)=>`<span class="w" style="${an('rise',b+0.1+i*0.17,.6)}">${w}</span>`).join(' ')}</h1></div>
 <div class="card" style="right:110px;top:90px;width:360px;height:540px;${an('cardin',b+0.2,.9)}"><img src="${P}tshirt.jpg" style="${an('kb',b,4,'linear')}"></div>
 <div class="chip" style="right:70px;top:520px;${an('pop',b+1.3,.5)}">Sur mesure</div></div>`);}
// S2
{const b=ls[1]; const rows=[['Un logo.','<polygon points="12,2 21,7 21,17 12,22 3,17 3,7"/><circle cx="12" cy="12" r="3"/>'],['Une idée.','<path d="M9 18h6M10 21h4M12 3a6 6 0 00-3.5 10.9c.6.5 1 1.2 1 2.1h5c0-.9.4-1.6 1-2.1A6 6 0 0012 3z"/>'],['Une équipe.','<circle cx="12" cy="8" r="3"/><circle cx="5.5" cy="10" r="2.2"/><circle cx="18.5" cy="10" r="2.2"/><path d="M6 20c0-3.5 2.7-5.5 6-5.5s6 2 6 5.5"/>']];
sc.push(`<div class="scene orange"><div class="ring" style="${an('spin',b,6,'linear')}"></div>
 <div style="position:absolute;left:110px;top:100px;display:grid;gap:18px">${rows.map((r,i)=>`<div style="display:flex;align-items:center;gap:26px;${an('slide',b+0.1+i*0.85,.6)}"><svg viewBox="0 0 24 24" width="92" height="92" fill="none" stroke="#fff" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round">${r[1]}</svg><span style="font:600 118px/1 Fraunces;color:#fff;letter-spacing:-.03em">${r[0]}</span></div>`).join('')}</div>
 <div style="position:absolute;right:110px;top:470px;font:600 34px Fraunces;color:#1f1b16;${an('up',b+2.4,.6)}">Qui y croit.</div></div>`);}
// S3
{const b=ls[2];
sc.push(`<div class="scene cream"><div style="position:absolute;left:84px;top:120px;width:560px"><div class="eyebrow" style="${an('up',b,.6)}">Personnalisation en ligne</div>
 <h1 style="font-size:78px;color:#1f1b16">${['Créez','en quelques','<em>clics.</em>'].map((w,i)=>`<span class="w" style="display:block;${an('rise',b+0.1+i*0.2,.6)}">${w}</span>`).join('')}</h1>
 <div style="display:flex;gap:12px;margin-top:30px;${an('up',b+1.2,.6)}">${['#1f1b16','#e8590c','#2b5fd9','#f1ede4'].map((c,i)=>`<span class="sw" style="background:${c};${an('sel',b+1.6+i*0.55,.4)}"></span>`).join('')}</div>
 <div class="ok" style="${an('pop',b+3.4,.5)}"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12l5 5 9-10"/></svg>Aperçu avant commande</div></div>
 <div class="card" style="right:130px;top:40px;width:430px;height:510px;background:#1f1b16;${an('cardin',b+0.2,.9)}"><img src="${P}tshirt.jpg">
 <div class="badge" style="left:50%;top:51%;${an('drop',b+1.0,.7)}"><b>TEAM</b><i>2026</i></div></div>
 <div class="cursor" style="${an('cur',b+0.6,1.6)}"></div></div>`);}
// S4
{const b=ls[3]; const it=[['tshirt.jpg','Tee-shirts'],['hoodie.jpg','Sweats'],['cap.jpg','Casquettes'],['workwear.jpg','Tenues d\u2019équipe']];
sc.push(`<div class="scene dark"><div class="glow" style="left:-200px;bottom:-240px;${an('pop',b,1.2)}"></div>
 <div style="position:absolute;left:84px;top:64px;${an('up',b,.6)}" class="eyebrow">Le catalogue</div>
 <div style="position:absolute;left:84px;top:104px;right:84px;display:grid;grid-template-columns:repeat(4,1fr);gap:22px">${it.map((x,i)=>`<div class="card" style="position:relative;height:400px;${an('cardup',b+0.2+i*0.5,.8)}"><img src="${P}${x[0]}" style="object-position:center ${i==2?'50':'35'}%"><span class="lab">${x[1]}</span></div>`).join('')}</div>
 <div style="position:absolute;left:84px;top:524px;font:500 30px Inter;color:#fffdf9;${an('up',b+3.2,.6)}">Imprimés avec soin, dans notre <span style="color:#ff8a4c">atelier connecté</span>.</div></div>`);}
// S5
{const b=ls[4]; const st=['Visuel validé','Impression','Pressage','Contrôle','Livraison'];
sc.push(`<div class="scene cream"><div style="position:absolute;left:84px;top:100px"><div class="eyebrow" style="${an('up',b,.6)}">Suivi de commande</div>
 <h1 style="font-size:76px;color:#1f1b16">${['Chaque étape,','<em>sous vos yeux.</em>'].map((w,i)=>`<span class="w" style="display:block;${an('rise',b+0.1+i*0.2,.6)}">${w}</span>`).join('')}</h1></div>
 <div style="position:absolute;left:110px;right:110px;top:410px;height:6px;background:#d9d0c0;border-radius:6px"><div style="height:100%;width:100%;background:#e8590c;border-radius:6px;transform-origin:left;${an('grow',b+0.8,3.2,'ease-in-out')}"></div></div>
 ${st.map((s,i)=>`<div style="position:absolute;left:${110+i*(1060/4)}px;top:392px;transform:translateX(-50%);text-align:center;width:180px"><div class="dot" style="${an('dotin',b+0.8+i*0.8,.4)}"></div><div style="margin-top:30px;font:600 21px Inter;color:#1f1b16;${an('up',b+0.9+i*0.8,.5)}">${s}</div></div>`).join('')}
 <div style="position:absolute;left:84px;top:520px;font:500 26px Inter;color:#6b6258;${an('up',b+3.4,.6)}">De la validation à la livraison.</div></div>`);}
// S6
{const b=ls[5]; const ch=['Carte bancaire','YouCan Pay','PayPal','À la livraison'];
sc.push(`<div class="scene dark"><div class="glow" style="right:-200px;bottom:-200px;${an('pop',b,1.2)}"></div>
 <div style="position:absolute;left:84px;top:110px"><div class="eyebrow" style="${an('up',b,.6)}">Paiement</div>
 <h1 style="font-size:88px">${['Payez','<em>simplement.</em>'].map((w,i)=>`<span class="w" style="display:block;${an('rise',b+0.1+i*0.2,.6)}">${w}</span>`).join('')}</h1></div>
 <div style="position:absolute;left:84px;top:400px;display:flex;flex-wrap:wrap;gap:16px;width:1000px">${ch.map((c,i)=>`<span class="pill" style="${an('pop',b+0.9+i*0.55,.5)}">${c}</span>`).join('')}</div>
 <div class="ok" style="position:absolute;left:84px;top:520px;background:#1f9d55;${an('pop',b+3.3,.5)}"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12l5 5 9-10"/></svg>Reçu envoyé par e-mail</div></div>`);}
// S7
{const b=ls[6]; const w=[['Club.','tshirt.jpg'],['Entreprise.','workwear.jpg'],['Créateur.','hoodie.jpg']];
sc.push(`<div class="scene cream"><div style="position:absolute;left:84px;top:96px;font:600 30px Inter;color:#6b6258;${an('up',b,.6)}">Que vous soyez un\u2026</div>
 <div style="position:absolute;left:84px;top:150px;display:grid;gap:4px">${w.map((x,i)=>`<span style="font:600 100px/1.04 Fraunces;letter-spacing:-.03em;color:#1f1b16;${an('hl',b+0.5+i*1.0,1.0,'linear')}">${x[0]}</span>`).join('')}</div>
 <div style="position:absolute;right:110px;top:70px;width:380px;height:540px">${w.map((x,i)=>`<div class="card" style="position:absolute;inset:0;${an('swap',b+0.5+i*1.0,1.0,'linear')}"><img src="${P}${x[1]}"></div>`).join('')}</div>
 <div style="position:absolute;left:84px;top:500px;font:600 42px Fraunces;color:#e8590c;${an('up',b+3.4,.6)}">PrintFlow s\u2019adapte à vous.</div></div>`);}
// S8
{const b=ls[7];
sc.push(`<div class="scene dark"><div class="glow" style="left:50%;top:50%;margin:-380px;width:760px;height:760px;${an('pop',b,1.4)}"></div>
 <div style="position:absolute;inset:0;display:grid;place-content:center;text-align:center;gap:26px"><div style="display:flex;gap:16px;align-items:center;justify-content:center;font:700 56px Inter;color:#fffdf9;${an('pop',b,.6)}">${logo(64)}PrintFlow</div>
 <h1 style="font-size:96px;margin:0">${['Imprimez','vos','<em>idées.</em>'].map((w,i)=>`<span class="w" style="${an('rise',b+0.3+i*0.2,.6)}">${w}</span>`).join(' ')}</h1>
 <div style="justify-self:center;${an('pop',b+1.5,.5)}"><span class="cta">Créer mon compte</span></div></div></div>`);}
const html=`<!doctype html><meta charset=utf-8><style>
@font-face{font-family:Inter;src:url(${FN}inter/files/inter-latin-wght-normal.woff2);font-weight:100 900}
@font-face{font-family:Fraunces;src:url(${FN}fraunces/files/fraunces-latin-wght-normal.woff2);font-weight:100 900}
*{box-sizing:border-box;margin:0;animation-play-state:paused !important}body{width:1280px;height:720px;overflow:hidden;font-family:Inter,sans-serif;background:#1f1b16;position:relative}
.scene{position:absolute;inset:0;opacity:0;overflow:hidden}.dark{background:#1f1b16;color:#fffdf9}.cream{background:#f6f2eb;color:#1f1b16}.orange{background:#e8590c}
h1{font-family:Fraunces,serif;font-weight:600;line-height:1.04;letter-spacing:-.03em}h1 em{font-style:normal;color:#e8590c}.dark h1 em{color:#ff7a33}
.w{display:inline-block}.eyebrow{font:600 16px Inter;letter-spacing:.16em;text-transform:uppercase;color:#e8590c;margin-bottom:18px}
.glow{position:absolute;width:700px;height:700px;border-radius:50%;background:radial-gradient(circle,#e8590c77,transparent 68%)}
.card{position:absolute;border-radius:22px;overflow:hidden;background:#2a251f;box-shadow:0 30px 70px #0006}.card img{width:100%;height:100%;object-fit:cover;display:block}
.lab{position:absolute;left:14px;bottom:14px;background:#fffdf9;color:#1f1b16;font:700 20px Inter;padding:8px 16px;border-radius:999px}
.chip{position:absolute;background:#e8590c;color:#fff;font:700 22px Inter;padding:12px 22px;border-radius:999px;box-shadow:0 10px 30px #0005}
.ring{position:absolute;right:-220px;top:-220px;width:700px;height:700px;border:2px dashed #ffffff88;border-radius:50%}
.sw{width:44px;height:44px;border-radius:50%;border:3px solid #fff;box-shadow:0 0 0 1px #d3c9b8}
.ok{display:inline-flex;gap:10px;align-items:center;background:#e8590c;color:#fff;font:700 24px Inter;padding:13px 24px;border-radius:999px;margin-top:26px}
.badge{position:absolute;width:112px;height:112px;margin:-56px 0 0 -56px;border-radius:50%;background:#e8590c;color:#fff;display:grid;place-content:center;text-align:center;border:4px solid #fff}.badge b{font:800 24px Inter;letter-spacing:.04em}.badge i{font:600 13px Inter;font-style:normal;letter-spacing:.2em}
.cursor{position:absolute;width:26px;height:26px;left:380px;top:560px;border-left:3px solid #1f1b16;border-top:3px solid #1f1b16;transform:rotate(-20deg);display:none}
.dot{width:26px;height:26px;border-radius:50%;background:#e8590c;margin:0 auto;border:5px solid #f6f2eb;box-shadow:0 0 0 2px #e8590c}
.pill{padding:18px 32px;border:2px solid #ffffff55;border-radius:999px;font:600 32px Inter;background:#2a251f}
.cta{display:inline-block;background:#e8590c;color:#fff;font:700 30px Inter;padding:20px 46px;border-radius:999px;animation:pulse 1.2s ease-in-out infinite}
.capt{position:absolute;left:0;right:0;bottom:30px;height:64px;z-index:5}.capt span{left:50%;bottom:0;transform:translateX(-50%);white-space:normal;width:max-content;max-width:1040px;text-align:center;background:#14110de6;color:#fff;font:600 26px/1.3 Inter;padding:8px 22px;border-radius:12px;opacity:0}
.wipe{position:absolute;inset:0;z-index:4;transform:translateX(-101%)}
@keyframes up{from{opacity:0;transform:translateY(24px)}to{opacity:1;transform:none}}
@keyframes rise{from{opacity:0;transform:translateY(60px) rotate(3deg)}to{opacity:1;transform:none}}
@keyframes pop{from{opacity:0;transform:scale(.6)}to{opacity:1;transform:none}}
@keyframes slide{from{opacity:0;transform:translateX(-120px)}to{opacity:1;transform:none}}
@keyframes cardin{from{opacity:0;transform:translateY(80px) rotate(6deg)}to{opacity:1;transform:rotate(-2deg)}}
@keyframes cardup{from{opacity:0;transform:translateY(120px)}to{opacity:1;transform:none}}
@keyframes kb{from{transform:scale(1)}to{transform:scale(1.08)}}
@keyframes spin{to{transform:rotate(60deg)}}
@keyframes drop{from{opacity:0;transform:translateY(-120px) scale(1.4)}to{opacity:1;transform:none}}
@keyframes sel{from{box-shadow:0 0 0 1px #d3c9b8}to{box-shadow:0 0 0 1px #d3c9b8}}
@keyframes grow{from{transform:scaleX(0)}to{transform:scaleX(1)}}
@keyframes dotin{from{opacity:0;transform:scale(0)}to{opacity:1;transform:scale(1)}}
@keyframes hl{0%{opacity:.25}15%,70%{opacity:1;color:#e8590c}100%{opacity:.25;color:#1f1b16}}
@keyframes swap{0%{opacity:0;transform:scale(.95)}15%,85%{opacity:1;transform:none}100%{opacity:0}}
@keyframes pulse{50%{transform:scale(1.05)}}
@keyframes sweep{from{transform:translateX(-101%)}to{transform:translateX(101%)}}
@keyframes scn{0%,100%{opacity:1}}
@keyframes capin{0%{opacity:0}8%,92%{opacity:1}100%{opacity:0}}
</style><body>
${sc.map((h,i)=>h.replace('<div class="scene','<div style="animation:scn '+(E[i]-B[i]).toFixed(2)+'s linear '+B[i].toFixed(2)+'s" class="scene')).join('\n')}
${B.slice(1).map((b,i)=>`<div class="wipe" style="background:#e8590c;animation:sweep .85s cubic-bezier(.65,0,.35,1) ${(b-0.425).toFixed(2)}s both"></div><div class="wipe" style="background:#1f1b16;z-index:3;animation:sweep .85s cubic-bezier(.65,0,.35,1) ${(b-0.425+0.1).toFixed(2)}s both"></div>`).join('')}
<div class="capt">${cap.map((c,i)=>`<span style="position:absolute;animation:capin ${(T.durs[i]+0.2).toFixed(2)}s linear ${ls[i].toFixed(2)}s both">${c}</span>`).join('')}</div>
</body>`;
fs.writeFileSync('page.html',html);
