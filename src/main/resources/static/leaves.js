(function () {
  'use strict';
  const $ = id => document.getElementById(id);
  const api = window.EmsApi.request;
  const statusNames = {DRAFT:'Taslak',PENDING_MANAGER_APPROVAL:'Yönetici onayı bekliyor',PENDING_HR_APPROVAL:'İK onayı bekliyor',APPROVED:'Onaylandı',REJECTED:'Reddedildi',CANCELLED:'İptal edildi'};
  const types = {ANNUAL:'Yıllık izin',SICK:'Hastalık izni',UNPAID:'Ücretsiz izin',EXCUSE:'Mazeret izni'};
  let me, rows = [], revision = 0, pendingDecision, busy = false;
  const has = p => me.permissions.includes(p);
  function message(text, error = false) { $('message').textContent = text; $('message').className = 'message' + (error ? ' error' : ''); $('message').hidden = false; }
  function element(tag, text, cls) { const el = document.createElement(tag); if(text != null) el.textContent = text; if(cls) el.className = cls; return el; }
  function button(parent, text, action, cls) { const b = element('button', text, cls); b.type = 'button'; b.disabled = busy; b.addEventListener('click', action); parent.appendChild(b); }
  function today() { const d = new Date(); return [d.getFullYear(), String(d.getMonth()+1).padStart(2,'0'), String(d.getDate()).padStart(2,'0')].join('-'); }
  function render() {
    const list = $('requests'); list.replaceChildren(); const filter = $('status-filter').value;
    const visible = rows.filter(r => filter === 'ALL' || (filter === 'WAITING' ? r.status.startsWith('PENDING_') : r.status === filter));
    $('list-status').textContent = visible.length ? visible.length + ' talep gösteriliyor' : 'Bu seçim için izin talebi bulunmuyor.';
    visible.forEach(r => {
      const item = element('article', null, 'request'); const top = element('div', null, 'request-top');
      top.append(element('h3', (r.employeeName || 'Çalışan #' + r.employeeId) + ' · #' + r.id), element('span', statusNames[r.status] || r.status, 'badge ' + r.status));
      item.append(top, element('p', (types[r.leaveType] || r.leaveType) + ' · ' + r.startDate + ' → ' + r.endDate + ' · ' + r.totalDays + ' iş günü'));
      if(r.reason) item.append(element('p',r.reason));
      if(r.managerComment) item.append(element('p','Yönetici: ' + r.managerComment,'help'));
      if(r.hrComment) item.append(element('p','İK: ' + r.hrComment,'help'));
      const actions = element('div', null, 'actions');
      if(r.employeeId === me.id) {
        if(r.status === 'DRAFT') button(actions,'Onaya gönder',() => mutate(r.id,'submit'));
        if(['DRAFT','PENDING_MANAGER_APPROVAL','PENDING_HR_APPROVAL'].includes(r.status) || (r.status === 'APPROVED' && r.startDate > today()))
          button(actions,'İptal et',() => mutate(r.id,'cancel'),'secondary');
      } else {
        const stage = r.status === 'PENDING_MANAGER_APPROVAL' && has('LEAVE_DECIDE_MANAGER') && $('scope').value === 'department' ? 'manager-decision'
          : r.status === 'PENDING_HR_APPROVAL' && has('LEAVE_DECIDE_HR') ? 'hr-decision' : null;
        if(stage) {
          button(actions,'Onayla',() => decide(r.id,stage,'APPROVE'));
          button(actions,'Reddet',() => decide(r.id,stage,'REJECT'),'danger');
        }
      }
      item.append(actions); list.append(item);
    });
  }
  async function refresh() {
    const current = ++revision; const scope = $('scope').value; $('list-status').textContent = 'Yükleniyor…';
    const path = scope === 'company' ? '/api/leave-requests' : scope === 'department' ? '/api/departments/' + me.managedDepartmentId + '/leave-requests' : '/api/me/leave-requests';
    try {
      const [data, balance] = await Promise.all([api(path),api('/api/me/leave-balance')]);
      if(current !== revision) return;
      rows = data; $('balance').textContent = 'Kullanılabilir yıllık izin: ' + balance.availableDays + ' gün'; render();
    } catch(e) { if(current === revision) { rows = []; render(); $('list-status').textContent = 'Talepler yüklenemedi.'; message(e.message,true); } }
  }
  async function mutate(id, action, body) {
    if(busy) return; busy = true; render(); $('decision-confirm').disabled = true;
    try {
      await api('/api/leave-requests/' + id + '/' + action, {method:'POST', ...(body ? {headers:{'Content-Type':'application/json'},body:JSON.stringify(body)} : {})});
      $('decision-dialog').close(); message('İzin talebi güncellendi.'); await refresh();
    } catch(e) { message(e.message,true); $('decision-dialog').close(); }
    finally { busy = false; $('decision-confirm').disabled = false; render(); }
  }
  async function decide(id,stage,decision) {
    pendingDecision = {id,stage,decision}; $('decision-title').textContent = '#' + id + (decision === 'APPROVE' ? ' · İzin onayı' : ' · İzin reddi');
    $('decision-comment').value = ''; $('decision-comment').required = decision === 'REJECT'; $('decision-dialog').showModal(); $('decision-comment').focus(); $('decision-context').textContent='Ekip uygunluğu kontrol ediliyor…';
    try {const context=await api('/api/workspace/leave-context/'+id);if(pendingDecision?.id===id)$('decision-context').textContent=context.departmentName+': aynı tarihlerde '+context.overlappingColleagues+' farklı çalışanın bekleyen veya onaylı izni var. Bu bir uyarıdır.';}catch(e){$('decision-context').textContent='Ekip uygunluğu alınamadı: '+e.message;}
  }
  document.addEventListener('DOMContentLoaded',async () => {
    try { me = await api('/api/me'); } catch(e) { message(e.message,true); return; }
    $('who').textContent = me.fullName;
    $('reports-link').hidden = !has('REPORT_COMPANY') && !has('REPORT_DEPARTMENT');
    if(has('LEAVE_READ_DEPARTMENT') && me.managedDepartmentId != null) {
      const option = element('option','Departman talepleri'); option.value = 'department'; $('scope').append(option);
    }
    if(has('LEAVE_READ_ALL')) { const option = element('option','Şirket talepleri'); option.value = 'company'; $('scope').append(option); }
    $('scope').addEventListener('change',refresh); $('refresh').addEventListener('click',refresh); $('status-filter').addEventListener('change',render);
    $('decision-close').addEventListener('click',() => $('decision-dialog').close());
    $('decision-form').addEventListener('submit',event => { event.preventDefault(); const p = pendingDecision;
      if(p) mutate(p.id,p.stage,{decision:p.decision,comment:$('decision-comment').value.trim()}); });
    $('leave-form').addEventListener('submit',async event => {
      event.preventDefault(); const form = event.currentTarget; const submit = form.querySelector('button'); submit.disabled = true;
      try {
        const body = Object.fromEntries(new FormData(form));
        await api('/api/me/leave-requests',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});
        form.reset(); $('scope').value = 'own'; $('status-filter').value = 'ALL'; message('Taslak oluşturuldu. Talebinizi listeden onaya gönderebilirsiniz.'); await refresh();
      } catch(e) { message(e.message,true); } finally { submit.disabled = false; }
    });
    const params = new URLSearchParams(location.search);
    if([...$('scope').options].some(o=>o.value===params.get('scope'))) $('scope').value=params.get('scope');
    if([...$('status-filter').options].some(o=>o.value===params.get('status'))) $('status-filter').value=params.get('status');
    await refresh();
  });
})();
