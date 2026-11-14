'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');

const DIR = path.join(__dirname, '../../main/resources/static/dashboard');
const read = f => fs.readFileSync(path.join(DIR, f), 'utf8');
const YEAR = new Date().getFullYear();

const perfReport = { year: YEAR - 1, period: 'ANNUAL', departments: [
  { departmentId: 1, departmentName: 'Ar-Ge', averageScore: 4.0, recordCount: 5,
    competencies: { quality: 4, productivity: 4, teamwork: 4, communication: 4, initiative: 4 } },
  { departmentId: 2, departmentName: 'Satış', averageScore: 3.0, recordCount: 5,
    competencies: { quality: 3, productivity: 3, teamwork: 3, communication: 3, initiative: 3 } }] };
const leaveReport = { year: YEAR, months: [1,2,3,4,5,6,7,8,9,10,11,12], maxLeaveDays: 2,
  departments: [{ id: 1, name: 'Ar-Ge' }], cells: [{ departmentIndex: 0, month: 7, leaveDays: 2 }] };
const headcountReport = { total: 3, departments: [{ departmentId: 1, departmentName: 'Ar-Ge', employeeCount: 3 }] };

const ME = {
  hr:       { id: 1, fullName: 'Hakan İnsan', roles: ['EMPLOYEE', 'HR'], managedDepartmentId: null,
              permissions: ['REPORT_COMPANY', 'PROFILE_READ_OWN'] },
  manager:  { id: 2, fullName: 'Mert Yönetici', roles: ['EMPLOYEE', 'DEPARTMENT_MANAGER'], managedDepartmentId: 7,
              permissions: ['REPORT_DEPARTMENT', 'PROFILE_READ_OWN'] },
  employee: { id: 3, fullName: 'Elif Çalışan', roles: ['EMPLOYEE'], managedDepartmentId: null,
              permissions: ['PROFILE_READ_OWN'] }
};

/** Sayfayı jsdom'da, sahte fetch ve sahte ECharts ile açar. routes: { yol-öneki: yanıt | (url) => Promise<Response> } */
async function openDashboard(routes) {
  const dom = new JSDOM(read('index.html').replace(/<script[^>]*><\/script>/g, ''), { runScripts: 'outside-only', url: 'http://localhost/dashboard/index.html' });
  const w = dom.window;
  const calls = [];
  const charts = {};
  w.fetch = (url) => {
    calls.push(url);
    const key = Object.keys(routes).find(k => url.startsWith(k));
    if (!key) { return Promise.resolve({ ok: false, status: 404, json: async () => ({}) }); }
    const handler = routes[key];
    if (handler instanceof Error) { return Promise.reject(handler); }
    if (typeof handler === 'function') { return handler(url); }
    return Promise.resolve({ ok: true, status: 200, json: async () => handler });
  };
  w.echarts = { init: (el) => {
    const chart = { el, options: [], cleared: 0, setOption(o) { this.options.push(o); }, clear() { this.cleared++; }, resize() {} };
    charts[el.id] = chart;
    return chart;
  } };
  w.eval(read('charts.js'));
  w.eval(read('app.js'));
  await new Promise(r => setTimeout(r, 30));
  return { w, doc: w.document, calls, charts, settle: () => new Promise(r => setTimeout(r, 30)) };
}

const ok = body => ({ ok: true, status: 200, json: async () => body });
const status = code => ({ ok: false, status: code, json: async () => ({}) });
const reportCalls = calls => calls.filter(c => c.startsWith('/api/reports'));

test('İK: şirket geneli üç uç noktayı doğru parametrelerle çağırır', async () => {
  const d = await openDashboard({ '/api/me': ME.hr, '/api/reports/company/performance-by-department': perfReport,
    '/api/reports/company/leave-intensity': leaveReport, '/api/reports/company/headcount-by-department': headcountReport });
  assert.deepEqual(reportCalls(d.calls).sort(), [
    `/api/reports/company/headcount-by-department`,
    `/api/reports/company/leave-intensity?year=${YEAR}`,
    `/api/reports/company/performance-by-department?year=${YEAR - 1}&period=ANNUAL`].sort());
  assert.equal(d.doc.getElementById('dashboard').hidden, false);
  assert.equal(d.doc.getElementById('headcount-card').hidden, false);
  assert.equal(d.doc.getElementById('scope').textContent, 'Şirket geneli');
  assert.equal(d.charts['performance-chart'].options.length, 1);
  assert.equal(d.charts['performance-chart'].options[0].yAxis.data.length, 2, 'karşılaştırmalı çubuk');
  assert.equal(d.charts['headcount-chart'].options[0].series[0].type, 'pie');
  assert.equal(d.charts['leave-chart'].options[0].series[0].type, 'heatmap');
  assert.equal(d.doc.getElementById('leave-chart').style.height, '240px', 'ısı haritası yüksekliği ayarlanır');
});

test('Departman yöneticisi: yalnızca KENDİ departman uç noktalarını çağırır, şirket geneline hiç istek atmaz', async () => {
  const d = await openDashboard({ '/api/me': ME.manager,
    '/api/reports/departments/7/performance': { year: YEAR - 1, period: 'ANNUAL', departments: [perfReport.departments[0]] },
    '/api/reports/departments/7/leave-intensity': leaveReport });
  assert.deepEqual(reportCalls(d.calls).sort(), [
    `/api/reports/departments/7/leave-intensity?year=${YEAR}`,
    `/api/reports/departments/7/performance?year=${YEAR - 1}&period=ANNUAL`].sort());
  assert.ok(!d.calls.some(c => c.includes('/company/')), 'şirket geneli uç noktaya istek atılmamalı');
  assert.equal(d.doc.getElementById('headcount-card').hidden, true, 'çalışan dağılımı yalnızca İK\'ya açık');
  assert.equal(d.doc.getElementById('scope').textContent, 'Departmanınız');
  const perfOption = d.charts['performance-chart'].options[0];
  assert.equal(perfOption.yAxis.data.length, 5, 'yönetici görünümü: 5 yetkinlik çubuğu');
  assert.equal(d.charts['headcount-chart'], undefined, 'çalışan grafiği hiç oluşturulmaz');
});

test('Rapor izni olmayan çalışan: bilgi mesajı görür, hiçbir rapor isteği atılmaz', async () => {
  const d = await openDashboard({ '/api/me': ME.employee });
  assert.equal(reportCalls(d.calls).length, 0);
  assert.equal(d.doc.getElementById('dashboard').hidden, true);
  assert.equal(d.doc.getElementById('notice').hidden, false);
  assert.match(d.doc.getElementById('notice').textContent, /yetkiniz yok/);
});

test('Yönetici izni var ama yönettiği departman yok (rol-kayıt kayması): erişim verilmez', async () => {
  const d = await openDashboard({ '/api/me': { ...ME.manager, managedDepartmentId: null } });
  assert.equal(reportCalls(d.calls).length, 0);
  assert.equal(d.doc.getElementById('dashboard').hidden, true);
});

test('Giriş yok (401 /api/me): anlaşılır mesaj', async () => {
  const d = await openDashboard({ '/api/me': () => Promise.resolve(status(401)) });
  assert.match(d.doc.getElementById('notice').textContent, /giriş yapın/);
});

test('Bir grafik 403 alırsa yalnızca o kartta hata görünür, diğerleri çizilir', async () => {
  const d = await openDashboard({ '/api/me': ME.hr,
    '/api/reports/company/performance-by-department': () => Promise.resolve(status(403)),
    '/api/reports/company/leave-intensity': leaveReport, '/api/reports/company/headcount-by-department': headcountReport });
  const s = d.doc.getElementById('performance-status');
  assert.equal(s.textContent, 'Bu veriyi görme yetkiniz yok');
  assert.ok(s.className.includes('error'));
  assert.equal(d.charts['performance-chart'].cleared, 1);
  assert.equal(d.charts['leave-chart'].options.length, 1, 'diğer grafikler etkilenmez');
  assert.equal(d.charts['headcount-chart'].options.length, 1);
});

test('Sunucu hata gövdesindeki mesaj gösterilir (400)', async () => {
  const d = await openDashboard({ '/api/me': ME.hr,
    '/api/reports/company/performance-by-department': () => Promise.resolve({ ok: false, status: 400, json: async () => ({ error: 'Yıl 2000 ile 2100 arasında olmalıdır: 1999' }) }),
    '/api/reports/company/leave-intensity': leaveReport, '/api/reports/company/headcount-by-department': headcountReport });
  assert.equal(d.doc.getElementById('performance-status').textContent, 'Yıl 2000 ile 2100 arasında olmalıdır: 1999');
});

test('Ağ hatası: "Sunucuya ulaşılamadı"', async () => {
  const d = await openDashboard({ '/api/me': ME.hr,
    '/api/reports/company/performance-by-department': new Error('boom'),
    '/api/reports/company/leave-intensity': leaveReport, '/api/reports/company/headcount-by-department': headcountReport });
  assert.equal(d.doc.getElementById('performance-status').textContent, 'Sunucuya ulaşılamadı');
});

test('Boş veri: "veri yok" mesajı ve grafik temizlenir', async () => {
  const d = await openDashboard({ '/api/me': ME.hr,
    '/api/reports/company/performance-by-department': { year: 2023, period: 'Q1', departments: [] },
    '/api/reports/company/leave-intensity': leaveReport, '/api/reports/company/headcount-by-department': headcountReport });
  assert.equal(d.doc.getElementById('performance-status').textContent, 'Bu seçim için veri yok');
  assert.equal(d.charts['performance-chart'].cleared, 1);
  assert.equal(d.charts['performance-chart'].options.length, 0);
});

test('Dönem değişince yeniden sorgulanır; GEÇ gelen eski yanıt yenisini ezmez', async () => {
  const pending = {};
  const d = await openDashboard({ '/api/me': ME.hr, '/api/reports/company/leave-intensity': leaveReport,
    '/api/reports/company/headcount-by-department': headcountReport,
    '/api/reports/company/performance-by-department': (url) => new Promise(resolve => {
      const period = new URL(url, 'http://x').searchParams.get('period');
      pending[period] = body => resolve(ok(body));
    }) });
  const select = d.doc.getElementById('performance-period');
  select.value = 'Q1'; select.dispatchEvent(new d.w.Event('change'));
  select.value = 'Q2'; select.dispatchEvent(new d.w.Event('change'));
  const mk = name => ({ year: YEAR - 1, period: 'x', departments: [{ ...perfReport.departments[0], departmentName: name }] });
  pending.Q2(mk('YENİ-Q2'));          // en son seçim ÖNCE döner
  await d.settle();
  pending.Q1(mk('ESKİ-Q1'));          // eski seçim SONRA döner: yok sayılmalı
  pending.ANNUAL(mk('ESKİ-ANNUAL'));
  await d.settle();
  const options = d.charts['performance-chart'].options;
  assert.equal(options.length, 1, 'yalnızca en son isteğin sonucu çizilmeli');
  assert.ok(JSON.stringify(options[0]).includes('YENİ-Q2'));
  assert.ok(!JSON.stringify(options[0]).includes('ESKİ'));
});

test('Kullanıcı adı HTML olarak yorumlanmaz (XSS)', async () => {
  const d = await openDashboard({ '/api/me': { ...ME.hr, fullName: '<img src=x onerror=alert(1)>' },
    '/api/reports/company/performance-by-department': perfReport,
    '/api/reports/company/leave-intensity': leaveReport, '/api/reports/company/headcount-by-department': headcountReport });
  const who = d.doc.getElementById('who');
  assert.equal(who.querySelectorAll('img').length, 0);
  assert.ok(who.textContent.includes('<img'));
});
