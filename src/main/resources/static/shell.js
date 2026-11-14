(function(){'use strict';
 const labels={EMPLOYEE:'Çalışan',DEPARTMENT_MANAGER:'Departman yöneticisi',HR:'İnsan kaynakları',SYSTEM_ADMIN:'Sistem admin'};
 document.addEventListener('DOMContentLoaded',async()=>{
  if(!window.EmsApi)return;let me;try{me=await EmsApi.request('/api/me');}catch(_){return;}
  document.body.classList.add('has-shell');
  const nav=document.createElement('aside');nav.className='sidebar';nav.setAttribute('aria-label','Ana menü');
  const brand=document.createElement('a');brand.className='shell-brand';brand.href='/app.html';brand.textContent='EMS';nav.append(brand);
  const sub=document.createElement('p');sub.className='shell-caption';sub.textContent='İnsan · Ekip · Gelişim';nav.append(sub);
  const has=p=>me.permissions.includes(p);const links=[['Ana sayfa','home','◈'],['Çalışanlar','employees','♙',has('EMPLOYEE_READ_ALL')||has('EMPLOYEE_READ_DEPARTMENT')],['Departmanlar','departments','▦'],['İzin yönetimi','/leaves.html','◷'],['Ekip takvimi','calendar','▤'],['Ücretler','salary','₺'],['Performans','performance','↗'],['Raporlar','reports','▥',has('REPORT_COMPANY')||has('REPORT_DEPARTMENT')],['Bildirimler','notifications','◉'],['İşlem geçmişi','activity','≡'],['Hesap yönetimi','accounts','⚙',has('ACCOUNT_READ_ALL')],['Profilim','profile','◎']];
  const list=document.createElement('nav');list.className='shell-nav';
  links.forEach(([label,page,icon,allowed])=>{if(allowed===false)return;const a=document.createElement('a');a.href=page.startsWith('/')?page:'/app.html#'+page;a.dataset.page=page;
   const symbol=document.createElement('span');symbol.textContent=icon;symbol.setAttribute('aria-hidden','true');a.append(symbol,document.createTextNode(label));list.append(a);});nav.append(list);
  const footer=document.createElement('div');footer.className='shell-user';const n=document.createElement('strong');n.textContent=me.fullName;const role=document.createElement('small');role.textContent=[...me.roles].filter(r=>r!=='EMPLOYEE').map(r=>labels[r]).join(' · ')||'Çalışan';footer.append(n,role);nav.append(footer);document.body.prepend(nav);
  const toggle=document.createElement('button');toggle.className='menu-toggle secondary';toggle.type='button';toggle.textContent='☰ Menü';toggle.setAttribute('aria-expanded','false');
  toggle.onclick=()=>{const open=document.body.classList.toggle('nav-open');toggle.setAttribute('aria-expanded',String(open));};document.querySelector('header')?.prepend(toggle);
  const active=()=>{const current=location.pathname.includes('leaves')?'/leaves.html':location.pathname.includes('dashboard')?'reports':location.hash.slice(1)||'home';nav.querySelectorAll('a[data-page]').forEach(a=>{a.classList.toggle('active',a.dataset.page===current);if(a.dataset.page===current)a.setAttribute('aria-current','page');else a.removeAttribute('aria-current');});document.body.classList.remove('nav-open');};active();window.addEventListener('hashchange',active);
 });
})();
