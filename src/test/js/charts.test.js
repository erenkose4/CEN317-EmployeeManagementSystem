'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const C = require(path.join(__dirname, '../../main/resources/static/dashboard/charts.js'));

const dept = (id, name, score, count) => ({
  departmentId: id, departmentName: name, averageScore: score, recordCount: count,
  competencies: { quality: 3.1, productivity: 3.2, teamwork: 3.3, communication: 3.4, initiative: 3.5 }
});
const XSS = '<img src=x onerror=alert(1)>';

test('escapeHtml kaçışlar', () => {
  assert.equal(C.escapeHtml(`<script>"a" & 'b'</script>`), '&lt;script&gt;&quot;a&quot; &amp; &#39;b&#39;&lt;/script&gt;');
  assert.equal(C.escapeHtml(42), '42');
});

test('weightedAverage kayıt sayısına göre ağırlıklıdır (düz ortalama değil)', () => {
  // 4.0 x 1 kayıt ve 2.0 x 9 kayıt -> (4 + 18) / 10 = 2.2 ; düz ortalama 3.0 olurdu
  assert.equal(C.weightedAverage([dept(1, 'A', '4.0', 1), dept(2, 'B', '2.0', 9)]), 2.2);
  assert.equal(C.weightedAverage([]), 0);
});

test('performans çubuğu: sıra, değerler, ters eksen, ortalama çizgisi ve renkler', () => {
  const opt = C.performanceBarOption({ departments: [dept(1, 'Ar-Ge', '4.00', 10), dept(2, 'Satış', '3.00', 10)] });
  assert.deepEqual(opt.yAxis.data, ['Ar-Ge', 'Satış']);
  assert.equal(opt.yAxis.inverse, true);
  assert.deepEqual(opt.series[0].data.map(d => d.value), [4, 3]);
  assert.equal(opt.xAxis.min, 0, 'çubuk grafiği 0\'dan başlamalı');
  assert.equal(opt.xAxis.max, 5);
  assert.deepEqual(opt.series[0].markLine.data, [{ xAxis: 3.5 }]);
  assert.notEqual(opt.series[0].data[0].itemStyle.color, opt.series[0].data[1].itemStyle.color, 'üstü/altı farklı renk');
});

test('tek departmanda "şirket ortalaması" çizgisi gösterilmez', () => {
  const opt = C.performanceBarOption({ departments: [dept(1, 'Ar-Ge', '4.00', 10)] });
  assert.equal(opt.series[0].markLine, undefined);
});

test('tooltip departman adını kaçışlar (XSS)', () => {
  const opt = C.performanceBarOption({ departments: [dept(1, XSS, '4.00', 3)] });
  const html = opt.tooltip.formatter([{ dataIndex: 0 }]);
  assert.ok(!html.includes('<img'), html);
  assert.ok(html.includes('&lt;img'));
});

test('yetkinlik grafiği 5 yetkinliği gösterir ve adı kaçışlar', () => {
  const view = dept(1, XSS, '3.4', 7);
  const opt = C.competencyBarOption(view);
  assert.deepEqual(opt.yAxis.data, ['Kalite', 'Verimlilik', 'Takım çalışması', 'İletişim', 'Girişim']);
  assert.deepEqual(opt.series[0].data, [3.1, 3.2, 3.3, 3.4, 3.5]);
  assert.ok(!opt.tooltip.formatter([{ name: 'Kalite', value: 3.1 }]).includes('<img'));
});

test('halka grafik: sıfır çalışanlı departman dilim üretmez, toplam ortada', () => {
  const opt = C.headcountPieOption({ total: 15, departments: [
    { departmentId: 1, departmentName: 'A', employeeCount: 10 },
    { departmentId: 2, departmentName: 'B', employeeCount: 5 },
    { departmentId: 3, departmentName: 'Boş', employeeCount: 0 }] });
  assert.deepEqual(opt.series[0].data, [{ name: 'A', value: 10 }, { name: 'B', value: 5 }]);
  assert.equal(opt.title.text, '15');
  assert.ok(!opt.tooltip.formatter({ name: XSS, value: 1, percent: 5 }).includes('<img'));
});

test('ısı haritası: [ay-1, departman, gün] eşlemesi ve ölçek', () => {
  const report = { year: 2026, months: [1, 2], maxLeaveDays: 12,
    departments: [{ id: 1, name: 'Finans' }, { id: 2, name: 'Satış' }],
    cells: [{ departmentIndex: 0, month: 7, leaveDays: 12 }, { departmentIndex: 1, month: 1, leaveDays: 3 }] };
  const opt = C.leaveHeatmapOption(report);
  assert.deepEqual(opt.series[0].data.map(d => d.value), [[6, 0, 12], [0, 1, 3]]);
  assert.equal(opt.visualMap.max, 12);
  assert.equal(opt.xAxis.data.length, 12);
  assert.deepEqual(opt.yAxis.data, ['Finans', 'Satış']);
  assert.equal(opt.series[0].data[0].label.color, '#ffffff', 'koyu hücrede beyaz etiket');
  assert.equal(opt.series[0].data[1].label.color, '#222222', 'açık hücrede koyu etiket');
  assert.equal(opt.series[0].label.formatter({ value: [0, 0, 0] }), '', 'sıfır etiketi gösterilmez');
});

test('ısı haritası: tüm veriler sıfırsa ölçek çökmez (max >= 1)', () => {
  const opt = C.leaveHeatmapOption({ departments: [{ id: 1, name: 'A' }], maxLeaveDays: 0,
    cells: [{ departmentIndex: 0, month: 1, leaveDays: 0 }] });
  assert.equal(opt.visualMap.max, 1);
});

test('ısı haritası tooltip departman adını kaçışlar', () => {
  const opt = C.leaveHeatmapOption({ departments: [{ id: 1, name: XSS }], maxLeaveDays: 1,
    cells: [{ departmentIndex: 0, month: 1, leaveDays: 1 }] });
  assert.ok(!opt.tooltip.formatter({ value: [0, 0, 1] }).includes('<img'));
});

test('heatmapHeight departman sayısıyla artar', () => {
  assert.ok(C.heatmapHeight({ departments: new Array(12).fill(0) }) > C.heatmapHeight({ departments: new Array(3).fill(0) }));
  assert.ok(C.heatmapHeight({ departments: [] }) >= 240);
});

// ---- Gerçek ECharts ile sunucu tarafı SVG render (yalnızca echarts kuruluysa)
let echarts = null;
try { echarts = require('echarts'); } catch (e) { /* npm install yapılmamış */ }

test('seçenekler gerçek ECharts ile hatasız render edilir', { skip: echarts ? false : 'echarts kurulu değil (npm install)' }, () => {
  const render = (option, w, h) => {
    const chart = echarts.init(null, null, { renderer: 'svg', ssr: true, width: w, height: h });
    chart.setOption(Object.assign({ animation: false }, option));
    const svg = chart.renderToSVGString();
    chart.dispose();
    return svg;
  };
  const bar = render(C.performanceBarOption({ departments: [dept(1, 'Ar-Ge', '4.00', 10), dept(2, 'Satış', '3.00', 10)] }), 600, 300);
  assert.ok(bar.includes('Ar-Ge') && bar.includes('Satış') && bar.includes('Şirket ort.'));
  const pie = render(C.headcountPieOption({ total: 15, departments: [{ departmentId: 1, departmentName: 'A', employeeCount: 15 }] }), 600, 300);
  assert.ok(pie.includes('15') && pie.includes('çalışan'));
  const heat = render(C.leaveHeatmapOption({ departments: [{ id: 1, name: 'Finans' }], maxLeaveDays: 5,
    cells: [{ departmentIndex: 0, month: 7, leaveDays: 5 }] }), 800, 240);
  assert.ok(heat.includes('Finans') && heat.includes('Tem'));
  const comp = render(C.competencyBarOption(dept(1, 'Ar-Ge', '3.4', 7)), 600, 240);
  assert.ok(comp.includes('Takım çalışması'));
});
