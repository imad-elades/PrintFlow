import { AfterViewInit, Component, ElementRef, OnDestroy, inject } from '@angular/core';
import { CONTACT } from './contact.config';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth.service';
import { ThemeToggleComponent } from './theme-toggle.component';

/** Public landing page (visitors who are not signed in). */
@Component({
  selector: 'pf-landing', standalone: true, imports: [RouterLink, ThemeToggleComponent],
  styles: [`
    :host { display:block; background:var(--bg); color:var(--text); min-height:100vh; }
    .wrap { max-width:1180px; margin:0 auto; padding:0 24px; }
    header.top { position:sticky; top:0; z-index:10; background:color-mix(in srgb, var(--bg) 88%, transparent); backdrop-filter:blur(10px); border-bottom:1px solid var(--line); }
    header.top .wrap { display:flex; align-items:center; gap:22px; height:64px; }
    .logo { display:flex; align-items:center; gap:10px; font:700 18px 'Inter Variable',sans-serif; color:var(--text); text-decoration:none !important; }
    .logo svg { width:26px; height:26px; stroke:var(--accent); fill:none; stroke-width:1.7; stroke-linecap:round; stroke-linejoin:round; }
    nav.links { display:flex; gap:18px; margin-left:12px; } nav.links a { color:var(--text2); font-weight:500; font-size:14px; white-space:nowrap; } nav.links a:hover { color:var(--text); text-decoration:none; }
    .sp { flex:1; }
    a.btn { white-space:nowrap; display:inline-block; padding:9px 18px; border-radius:999px; font-weight:600; font-size:14px; text-decoration:none !important; transition:transform .12s, background .15s; }
    a.btn:hover { transform:translateY(-1px); } a.primary { background:var(--accent); color:#fff; } a.primary:hover { background:#b83c08; }
    a.ghost { color:var(--text); border:1px solid var(--line2); background:var(--surface); } a.ghost:hover { background:var(--surface2); }
    .hero { padding:72px 24px 56px; display:grid; grid-template-columns:1.05fr 1fr; gap:48px; align-items:center; }
    .eyebrow { font:600 12px 'Inter Variable',sans-serif; letter-spacing:.12em; text-transform:uppercase; color:var(--accent); margin-bottom:14px; }
    h1.h { font:600 clamp(36px,5vw,58px)/1.05 'Fraunces',Georgia,serif !important; letter-spacing:-.025em; margin:0 0 18px; }
    h1.h em { font-style:normal; color:var(--accent); }
    .lead { font-size:18px; line-height:1.55; color:var(--text2); max-width:520px; margin:0 0 28px; }
    .cta { display:flex; gap:12px; flex-wrap:wrap; } .cta a.btn { padding:13px 24px; font-size:15px; }
    .note { margin-top:18px; font-size:13px; color:var(--text2); }
    .collage { display:grid; grid-template-columns:1fr 1fr; grid-template-rows:200px 200px; gap:12px; }
    .collage figure { margin:0; border-radius:16px; overflow:hidden; position:relative; background:var(--surface2); box-shadow:var(--shadow); }
    .collage figure:nth-child(1) { grid-row:span 2; } .collage img { width:100%; height:100%; object-fit:cover; display:block; transition:transform .5s; } .collage figure:hover img { transform:scale(1.04); }
    .collage figcaption { position:absolute; left:10px; bottom:10px; background:#1f1b16cc; color:#fff; font-size:12px; padding:3px 10px; border-radius:999px; }
    section { padding:64px 0; } section.alt { background:var(--surface); border-top:1px solid var(--line); border-bottom:1px solid var(--line); }
    h2.s { font:600 clamp(28px,3.6vw,40px)/1.1 'Fraunces',Georgia,serif !important; letter-spacing:-.02em; margin:0 0 12px; } p.sub { color:var(--text2); font-size:17px; max-width:640px; margin:0 0 36px; }
    .vid { border-radius:20px; overflow:hidden; background:#000; box-shadow:0 20px 60px #0004; border:1px solid var(--line); aspect-ratio:16/9; } .vid video { width:100%; height:100%; display:block; background:#000; }
    .steps { display:grid; grid-template-columns:repeat(4,1fr); gap:18px; counter-reset:s; }
    .step { background:var(--bg); border:1px solid var(--line); border-radius:16px; padding:22px; position:relative; counter-increment:s; }
    .step::before { content:counter(s, decimal-leading-zero); font:600 13px 'Inter Variable',sans-serif; color:var(--accent); letter-spacing:.1em; } .step h3 { font:600 18px 'Inter Variable',sans-serif !important; text-transform:none; letter-spacing:0; color:var(--text); margin:8px 0 6px; } .step p { margin:0; color:var(--text2); font-size:14px; line-height:1.55; }
    .prods { display:grid; grid-template-columns:repeat(3,1fr); gap:16px; } .prod { border-radius:16px; overflow:hidden; background:var(--surface); border:1px solid var(--line); }
    .prod img { width:100%; height:210px; object-fit:cover; display:block; } .prod div { padding:14px 16px; } .prod b { display:block; font-size:16px; } .prod span { color:var(--text2); font-size:13px; }
    .pay { display:flex; flex-wrap:wrap; gap:10px; } .chip { padding:8px 16px; border:1px solid var(--line2); border-radius:999px; background:var(--surface); font-weight:600; font-size:14px; }
    .twin { display:grid; grid-template-columns:1fr 1.15fr; gap:44px; align-items:center; } .twin img { width:100%; border-radius:16px; border:1px solid var(--line); box-shadow:var(--shadow); }
    ul.ticks { list-style:none; padding:0; margin:18px 0 0; display:grid; gap:10px; } ul.ticks li { padding-left:26px; position:relative; color:var(--text2); line-height:1.5; } ul.ticks li::before { content:''; position:absolute; left:2px; top:7px; width:12px; height:6px; border-left:2px solid var(--accent); border-bottom:2px solid var(--accent); transform:rotate(-45deg); }
    .band { background:var(--ink); color:#fffdf9; border-radius:24px; padding:48px; display:flex; align-items:center; justify-content:space-between; gap:24px; flex-wrap:wrap; } .band h2 { font:600 32px 'Fraunces',serif !important; margin:0 0 6px; } .band p { margin:0; color:#c9c0b2; }
    footer { padding:36px 0 48px; color:var(--text2); font-size:13px; border-top:1px solid var(--line); } footer .wrap { display:flex; justify-content:space-between; gap:16px; flex-wrap:wrap; }
    @media (max-width:1100px) { nav.links { display:none; } }
    @media (max-width:900px) { .hero, .twin { grid-template-columns:1fr; } .steps { grid-template-columns:1fr 1fr; } .prods { grid-template-columns:1fr 1fr; } nav.links { display:none; } .hero { padding-top:36px; } .collage { grid-template-rows:150px 150px; } }
    @media (max-width:560px) { a.btn { padding:8px 12px; font-size:13px; } .steps, .prods { grid-template-columns:1fr; } header.top .wrap { gap:10px; } .hide-sm { display:none; } .band { padding:28px; } }
    .rv { opacity:0; transform:translateY(18px); transition:opacity .7s ease, transform .7s cubic-bezier(.2,.7,.2,1); } .rv.in { opacity:1; transform:none; }
    @media (prefers-reduced-motion:reduce) { .rv { opacity:1; transform:none; transition:none; } }
    .trust { display:grid; grid-template-columns:repeat(4,1fr); gap:0; border:1px solid var(--line); border-radius:18px; background:var(--surface); overflow:hidden; margin-top:-8px; }
    .trust div { padding:20px 22px; border-right:1px solid var(--line); display:flex; gap:12px; align-items:flex-start; } .trust div:last-child { border-right:0; }
    .trust svg { flex:none; width:24px; height:24px; stroke:var(--accent); fill:none; stroke-width:1.7; stroke-linecap:round; stroke-linejoin:round; margin-top:2px; }
    .trust b { display:block; font-size:14.5px; } .trust span { color:var(--text2); font-size:13px; line-height:1.45; }
    .faq { max-width:820px; } details { border-bottom:1px solid var(--line); padding:18px 0; } summary { cursor:pointer; font-weight:600; font-size:17px; list-style:none; display:flex; justify-content:space-between; gap:16px; } summary::-webkit-details-marker { display:none; }
    summary::after { content:'+'; color:var(--accent); font-size:22px; line-height:1; transition:transform .2s; } details[open] summary::after { transform:rotate(45deg); } details p { color:var(--text2); line-height:1.6; margin:12px 0 0; max-width:700px; }
    .contact { display:grid; grid-template-columns:.9fr 1.1fr; gap:48px; align-items:start; }
    .cinfo { display:grid; gap:18px; margin-top:8px; } .cinfo div { display:flex; gap:14px; align-items:flex-start; } .cinfo svg { flex:none; width:22px; height:22px; stroke:var(--accent); fill:none; stroke-width:1.7; stroke-linecap:round; stroke-linejoin:round; margin-top:2px; }
    .cinfo small { display:block; color:var(--text2); font-size:12px; letter-spacing:.06em; text-transform:uppercase; } .cinfo a, .cinfo span.v { font-size:16px; font-weight:500; color:var(--text); }
    .todo { display:inline-block; margin-left:8px; font:600 10px 'Inter Variable',sans-serif; letter-spacing:.06em; text-transform:uppercase; color:#8a5a00; background:#ffe8a8; padding:2px 7px; border-radius:999px; vertical-align:middle; }
    form.cf { background:var(--surface); border:1px solid var(--line); border-radius:20px; padding:28px; display:grid; grid-template-columns:1fr 1fr; gap:14px; box-shadow:var(--shadow); }
    form.cf label { display:grid; gap:6px; font-size:13px; font-weight:600; color:var(--text2); } form.cf .full { grid-column:1/-1; }
    form.cf input, form.cf textarea, form.cf select { font:inherit; font-size:15px; font-weight:400; color:var(--text); background:var(--bg); border:1px solid var(--line2); border-radius:10px; padding:11px 13px; width:100%; }
    form.cf input:focus, form.cf textarea:focus, form.cf select:focus { outline:2px solid var(--accent); outline-offset:1px; border-color:transparent; }
    form.cf textarea { min-height:120px; resize:vertical; } form.cf button { grid-column:1/-1; justify-self:start; border:0; cursor:pointer; font:inherit; font-weight:600; background:var(--accent); color:#fff; padding:13px 26px; border-radius:999px; }
    form.cf button:hover { background:#b83c08; } form.cf .hint { grid-column:1/-1; font-size:12px; color:var(--text2); margin:0; }
    footer .cols { display:grid; grid-template-columns:1.4fr 1fr 1fr 1fr; gap:32px; width:100%; } footer h4 { margin:0 0 10px; font-size:12px; letter-spacing:.1em; text-transform:uppercase; color:var(--text); } footer a { display:block; color:var(--text2); padding:3px 0; } footer .legal { grid-column:1/-1; border-top:1px solid var(--line); padding-top:18px; margin-top:8px; display:flex; justify-content:space-between; gap:12px; flex-wrap:wrap; }
    .hero h1.h, .hero .lead, .hero .cta, .hero .note, .hero .eyebrow { animation:up .8s cubic-bezier(.2,.7,.2,1) both; } .hero .lead { animation-delay:.1s } .hero .cta { animation-delay:.2s } .hero .note { animation-delay:.3s }
    @keyframes up { from { opacity:0; transform:translateY(16px); } to { opacity:1; transform:none; } }
    @media (prefers-reduced-motion:reduce) { .hero * { animation:none !important; } }
    @media (max-width:900px) { .trust { grid-template-columns:1fr 1fr; } .trust div:nth-child(2) { border-right:0; } .trust div:nth-child(-n+2) { border-bottom:1px solid var(--line); } .contact { grid-template-columns:1fr; } footer .cols { grid-template-columns:1fr 1fr; } }
    @media (max-width:560px) { .trust { grid-template-columns:1fr; } .trust div { border-right:0; border-bottom:1px solid var(--line); } form.cf { grid-template-columns:1fr; padding:20px; } }
  `],
  template: `
  <header class="top"><div class="wrap">
    <a class="logo" routerLink="/"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="3" width="16" height="7" rx="1.5"/><path d="M7 10v4h10v-4"/><rect x="7" y="14" width="10" height="7" rx="1"/></svg>PrintFlow</a>
    <nav class="links" aria-label="Sections"><a href="#presentation">Vidéo</a><a href="#comment">Étapes</a><a href="#catalogue">Catalogue</a><a href="#paiement">Paiement</a><a href="#atelier">Atelier</a><a href="#faq">FAQ</a><a href="#contact">Contact</a></nav>
    <span class="sp"></span>
    <span class="hide-sm"><pf-theme-toggle /></span>
    <a class="btn ghost" href="javascript:void(0)" (click)="auth.login()" role="button">Connexion</a>
    <a class="btn primary" routerLink="/inscription">Créer un compte</a>
  </div></header>

  <main>
  <div class="wrap hero">
    <div>
      <div class="eyebrow">Impression textile à la demande</div>
      <h1 class="h">Votre marque sur chaque textile. <em>Fabriquée à la commande</em>, suivie jusqu'à la livraison.</h1>
      <p class="lead">T-shirts, sweats, polos, casquettes, vêtements de travail : choisissez, personnalisez en ligne, payez comme vous le souhaitez au Maroc, et suivez la fabrication dans notre atelier connecté.</p>
      <div class="cta"><a class="btn primary" routerLink="/inscription">Créer mon compte</a><a class="btn ghost" href="#presentation">Voir la présentation (40 s)</a></div>
      <div class="note">Compte gratuit. Particuliers et entreprises.</div>
    </div>
    <div class="collage" aria-hidden="true">
      <figure><img src="assets/products/tshirt.jpg" alt=""><figcaption>Tee-shirts</figcaption></figure>
      <figure><img src="assets/products/hoodie.jpg" alt=""><figcaption>Sweats</figcaption></figure>
      <figure><img src="assets/products/cap.jpg" alt=""><figcaption>Casquettes</figcaption></figure>
    </div>
  </div>

  <div class="wrap" style="margin-top:8px"><div class="trust rv" role="list">
    <div role="listitem"><svg viewBox="0 0 24 24"><path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/></svg><p style="margin:0"><b>Aperçu avant commande</b><span>Vous voyez le rendu avant de payer.</span></p></div>
    <div role="listitem"><svg viewBox="0 0 24 24"><path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/><path d="M9 12l2 2 4-4"/></svg><p style="margin:0"><b>Visuel validé</b><span>Contrôlé avant toute impression.</span></p></div>
    <div role="listitem"><svg viewBox="0 0 24 24"><rect x="2" y="5" width="20" height="14" rx="2"/><path d="M2 10h20"/></svg><p style="margin:0"><b>Paiement local</b><span>CMI, YouCan Pay, PayPal, livraison.</span></p></div>
    <div role="listitem"><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg><p style="margin:0"><b>Suivi de fabrication</b><span>Chaque étape visible en ligne.</span></p></div>
  </div></div>

  <section id="presentation" class="alt"><div class="wrap">
    <h2 class="s rv">PrintFlow en 40 secondes</h2>
    <p class="sub rv">Imprimez vos idées : créez en ligne, payez simplement, suivez chaque étape.</p>
    <div class="vid"><video controls preload="metadata" playsinline poster="assets/presentation-poster.jpg" aria-label="Vidéo de présentation de PrintFlow">
      <source src="assets/presentation.mp4" type="video/mp4"><track kind="captions" src="assets/presentation.fr.vtt" srclang="fr" label="Français">
      Votre navigateur ne lit pas les vidéos.</video></div>
  </div></section>

  <section id="comment"><div class="wrap">
    <h2 class="s rv">Comment ça marche</h2>
    <p class="sub rv">Quatre étapes, sans formulaire interminable.</p>
    <div class="steps rv">
      <div class="step"><h3>Choisissez</h3><p>Un produit du catalogue, une taille, une couleur, la quantité.</p></div>
      <div class="step"><h3>Personnalisez</h3><p>Ajoutez votre visuel. Il est vérifié puis validé avant toute impression.</p></div>
      <div class="step"><h3>Payez</h3><p>Carte bancaire, PayPal, à la livraison ou par virement. Un reçu vous est envoyé par e-mail.</p></div>
      <div class="step"><h3>Suivez</h3><p>De la confirmation à l'expédition, chaque étape de fabrication est visible dans « Mes commandes ».</p></div>
    </div>
  </div></section>

  <section id="catalogue" class="alt"><div class="wrap">
    <h2 class="s rv">Le catalogue</h2>
    <p class="sub rv">Des bases de qualité, imprimées en transfert DTF ou en pressage à chaud.</p>
    <div class="prods rv">
      <div class="prod"><img src="assets/products/tshirt.jpg" alt="Tee-shirt blanc"><div><b>Tee-shirts</b><span>Plusieurs tailles et couleurs</span></div></div>
      <div class="prod"><img src="assets/products/hoodie.jpg" alt="Sweat à capuche"><div><b>Sweats à capuche</b><span>Pour les équipes, les clubs et les marques</span></div></div>
      <div class="prod"><img src="assets/products/polo.jpg" alt="Polo"><div><b>Polos</b><span>Impression poitrine ou dos</span></div></div>
      <div class="prod"><img src="assets/products/cap.jpg" alt="Casquette"><div><b>Casquettes</b><span>Impression sur la face avant</span></div></div>
      <div class="prod"><img src="assets/products/workwear.jpg" alt="Veste de travail"><div><b>Vêtements de travail</b><span>Logo de l'entreprise, séries régulières</span></div></div>
      <div class="prod"><img src="assets/products/tote.jpg" alt="Tote bag"><div><b>Sacs tote</b><span>Goodies et événements</span></div></div>
    </div>
  </div></section>

  <section id="paiement"><div class="wrap">
    <h2 class="s rv">Payez comme vous voulez</h2>
    <p class="sub rv">Les moyens de paiement utilisés au Maroc, avec confirmation et reçu automatiques.</p>
    <div class="pay"><span class="chip">Carte bancaire marocaine (CMI)</span><span class="chip">YouCan Pay</span><span class="chip">PayPal</span><span class="chip">Paiement à la livraison</span><span class="chip">Virement bancaire</span></div>
  </div></section>

  <section id="atelier" class="alt"><div class="wrap twin">
    <div>
      <h2 class="s rv">Un atelier connecté</h2>
      <p style="color:var(--text2);font-size:17px;line-height:1.55;margin:0">Chaque machine remonte ses mesures en continu. Les équipes voient l'état de l'atelier en direct, et les anomalies sont signalées avant qu'elles ne coûtent des pièces.</p>
      <ul class="ticks"><li>Jumeau numérique 3D : impression, pressage, séchage, finition, stock</li><li>Niveaux d'encre, film restant, température, pression, énergie</li><li>Rendement (TRS) et alarmes en français</li><li>Calcul de nidation des motifs sur le film DTF</li></ul>
    </div>
    <img src="assets/landing/twin.jpg" alt="Jumeau numérique de l'atelier PrintFlow">
  </div></section>

  <section id="faq"><div class="wrap faq">
    <h2 class="s rv">Questions fréquentes</h2>
    <p class="sub rv">Les réponses essentielles avant de passer commande.</p>
    <div class="rv">
    <details><summary>Comment mon visuel est-il validé ?</summary><p>Après votre commande, l'équipe vérifie la qualité et le format de votre visuel. Il est validé avant toute impression, et vous êtes prévenu en cas de problème.</p></details>
    <details><summary>Quels moyens de paiement sont acceptés ?</summary><p>Carte bancaire marocaine (CMI), YouCan Pay, PayPal, paiement à la livraison et virement bancaire. Un reçu est envoyé par e-mail.</p></details>
    <details><summary>Puis-je commander pour mon entreprise ou mon club ?</summary><p>Oui. À la création du compte, choisissez « Entreprise » et renseignez les informations de votre société.</p></details>
    <details><summary>Comment suivre ma commande ?</summary><p>Connectez-vous et ouvrez « Mes commandes » : vous y voyez chaque étape de fabrication jusqu'à l'expédition.</p></details>
    <details><summary>Comment vous contacter ?</summary><p>Utilisez le formulaire ci-dessous ou écrivez-nous directement par e-mail.</p></details>
    </div>
  </div></section>

  <section id="contact" class="alt"><div class="wrap contact">
    <div>
      <h2 class="s rv">Parlons de votre projet</h2>
      <p class="sub rv" style="margin-bottom:12px">Une question, un devis pour une série, un besoin particulier ? Écrivez-nous.</p>
      <div class="cinfo rv">
        <div><svg viewBox="0 0 24 24"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="M3 7l9 6 9-6"/></svg><p style="margin:0"><small>E-mail</small><a [href]="'mailto:' + c.email">{{ c.email }}</a>@if (c.placeholder) {<span class="todo">À renseigner</span>}</p></div>
        <div><svg viewBox="0 0 24 24"><path d="M5 4h4l2 5-2.5 1.5a11 11 0 005 5L15 13l5 2v4a2 2 0 01-2 2A16 16 0 013 6a2 2 0 012-2z"/></svg><p style="margin:0"><small>Téléphone</small><span class="v">{{ c.phone }}</span>@if (c.placeholder) {<span class="todo">À renseigner</span>}</p></div>
        <div><svg viewBox="0 0 24 24"><path d="M12 21s7-6 7-11a7 7 0 10-14 0c0 5 7 11 7 11z"/><circle cx="12" cy="10" r="2.5"/></svg><p style="margin:0"><small>Atelier</small><span class="v">{{ c.address }}</span>@if (c.placeholder) {<span class="todo">À renseigner</span>}</p></div>
        <div><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg><p style="margin:0"><small>Horaires</small><span class="v">{{ c.hours }}</span>@if (c.placeholder) {<span class="todo">À renseigner</span>}</p></div>
      </div>
    </div>
    <form class="cf rv" (submit)="send($event, n.value, e.value, s.value, m.value)">
      <label>Nom<input #n name="nom" required autocomplete="name" maxlength="80"></label>
      <label>E-mail<input #e name="email" type="email" required autocomplete="email" maxlength="120"></label>
      <label class="full">Sujet<select #s name="sujet"><option>Demande de devis</option><option>Question sur une commande</option><option>Partenariat</option><option>Autre</option></select></label>
      <label class="full">Message<textarea #m name="message" required maxlength="2000"></textarea></label>
      <button type="submit">Envoyer le message</button>
      <p class="hint">Le bouton ouvre votre application e-mail avec le message prêt à envoyer.</p>
    </form>
  </div></section>

  <section><div class="wrap"><div class="band">
    <div><h2>Prêt à lancer votre première commande ?</h2><p>Créez votre compte en une minute.</p></div>
    <a class="btn primary" routerLink="/inscription" style="padding:14px 28px;font-size:16px">Créer mon compte</a>
  </div></div></section>
  </main>

  <footer><div class="wrap"><div class="cols">
    <div><a class="logo" routerLink="/" style="padding:0"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="3" width="16" height="7" rx="1.5"/><path d="M7 10v4h10v-4"/><rect x="7" y="14" width="10" height="7" rx="1"/></svg>PrintFlow</a><p style="margin:10px 0 0;max-width:280px;line-height:1.55">Plateforme d'impression textile à la demande, de la commande à la livraison.</p></div>
    <div><h4>Découvrir</h4><a href="#comment">Comment ça marche</a><a href="#catalogue">Catalogue</a><a href="#paiement">Paiement</a><a href="#atelier">Atelier connecté</a></div>
    <div><h4>Compte</h4><a routerLink="/inscription">Créer un compte</a><a href="javascript:void(0)" (click)="auth.login()">Se connecter</a></div>
    <div><h4>Aide</h4><a href="#faq">FAQ</a><a href="#contact">Contact</a></div>
    <div class="legal"><span>© PrintFlow. Tous droits réservés.</span><span>Fabriqué au Maroc</span></div>
  </div></div></footer>
  `,
})
export class LandingPage implements AfterViewInit, OnDestroy {
  auth = inject(AuthService); c = CONTACT; private el = inject(ElementRef); private io?: IntersectionObserver;
  ngAfterViewInit() {
    const items: HTMLElement[] = Array.from(this.el.nativeElement.querySelectorAll('.rv'));
    if (typeof IntersectionObserver === 'undefined') { items.forEach(i => i.classList.add('in')); return; }
    this.io = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add('in'); this.io?.unobserve(e.target); } }), { threshold: 0.08 });
    items.forEach(i => this.io!.observe(i));
  }
  ngOnDestroy() { this.io?.disconnect(); }
  send(ev: Event, nom: string, email: string, sujet: string, msg: string) {
    ev.preventDefault();
    const body = `${msg}\n\n— ${nom} (${email})`;
    window.location.href = `mailto:${this.c.email}?subject=${encodeURIComponent('[PrintFlow] ' + sujet)}&body=${encodeURIComponent(body)}`;
  }
}
