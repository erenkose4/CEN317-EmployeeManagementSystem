/**
 * Dashboard grafik SEÇENEK üreticileri (Apache ECharts 6).
 *
 * Bu dosya DOM'a ve ağa dokunmaz: yalnızca "API'den gelen JSON -> ECharts option nesnesi" dönüşümü yapar.
 * Böylece (1) tarayıcıda <script> ile, (2) Node'da require() ile kullanılabilir ve gerçek ECharts ile
 * sunucu tarafında SVG'ye render edilerek test edilebilir.
 *
 * GÜVENLİK: Departman adları veritabanından gelir; ECharts tooltip'leri HTML olarak çizdiği için
 * tooltip metinlerine giren her dış veri escapeHtml() ile kaçışlanır (XSS önlemi).
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) {
    module.exports = factory();
  } else {
    root.EmsCharts = factory();
  }
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  var MONTHS = ['Oca', 'Şub', 'Mar', 'Nis', 'May', 'Haz', 'Tem', 'Ağu', 'Eyl', 'Eki', 'Kas', 'Ara'];
  var COLOR_ABOVE = '#2f6fdb';   // şirket ortalamasının üstü
  var COLOR_BELOW = '#e8833a';   // şirket ortalamasının altı

  function escapeHtml(value) {
    return String(value)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  /** Kayıt sayısına göre ağırlıklı şirket ortalaması (departman ortalamalarının düz ortalaması yanıltır). */
  function weightedAverage(departments) {
    var sum = 0, n = 0;
    departments.forEach(function (d) { sum += Number(d.averageScore) * d.recordCount; n += d.recordCount; });
    return n === 0 ? 0 : Math.round((sum / n) * 100) / 100;
  }

  // ------------------------------------------------------------------------------------------------
  // 1) BAR: departman bazlı ortalama performans  (GET /api/reports/.../performance...)
  // ------------------------------------------------------------------------------------------------
  function performanceBarOption(report) {
    var depts = report.departments;
    var avg = weightedAverage(depts);
    // Şirket ortalaması çizgisi yalnızca birden fazla departman varsa anlamlıdır. Departman yöneticisinin
    // görünümünde API tek departman döndürür; çizgi çubuğun kendisi olur ve yanlışlıkla "şirket ort." diye etiketlenirdi.
    var showAverage = depts.length > 1;
    return {
      aria: { enabled: true },
      grid: { left: 12, right: 48, top: showAverage ? 36 : 16, bottom: 8, containLabel: true },
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        formatter: function (params) {
          var d = depts[params[0].dataIndex];
          var c = d.competencies;
          return '<b>' + escapeHtml(d.departmentName) + '</b><br/>' +
            'Ortalama: <b>' + d.averageScore + '</b> (' + d.recordCount + ' kayıt)<br/>' +
            'Kalite: ' + c.quality + ' · Verimlilik: ' + c.productivity + '<br/>' +
            'Takım çalışması: ' + c.teamwork + '<br/>' +
            'İletişim: ' + c.communication + ' · Girişim: ' + c.initiative;
        }
      },
      xAxis: { type: 'value', min: 0, max: 5, interval: 1, name: 'Puan (1-5)', nameLocation: 'end' },
      yAxis: {
        type: 'category',
        inverse: true,                       // API azalan sıralı: en yüksek puan en üstte
        data: depts.map(function (d) { return d.departmentName; }),
        axisLabel: { width: 130, overflow: 'truncate' }
      },
      series: [{
        type: 'bar',
        barMaxWidth: 28,
        data: depts.map(function (d) {
          var color = Number(d.averageScore) >= avg ? COLOR_ABOVE : COLOR_BELOW;
          return { value: Number(d.averageScore), itemStyle: { color: color, borderRadius: [0, 4, 4, 0] } };
        }),
        label: { show: true, position: 'right', formatter: '{c}' },
        markLine: showAverage ? {
          symbol: 'none',
          silent: true,
          lineStyle: { type: 'dashed', color: '#666' },
          label: { formatter: 'Şirket ort. ' + avg, position: 'start' },   // 'end' alttaki eksen etiketine biner
          data: [{ xAxis: avg }]
        } : undefined
      }]
    };
  }

  // ------------------------------------------------------------------------------------------------
  // 1b) BAR: tek departmanın 5 yetkinlik ortalaması (departman yöneticisi görünümü)
  // ------------------------------------------------------------------------------------------------
  var COMPETENCY_LABELS = [
    ['quality', 'Kalite'], ['productivity', 'Verimlilik'], ['teamwork', 'Takım çalışması'],
    ['communication', 'İletişim'], ['initiative', 'Girişim']
  ];

  function competencyBarOption(departmentView) {
    var c = departmentView.competencies;
    return {
      aria: { enabled: true },
      grid: { left: 12, right: 48, top: 16, bottom: 8, containLabel: true },
      tooltip: {
        trigger: 'axis', axisPointer: { type: 'shadow' },
        formatter: function (params) {
          return '<b>' + escapeHtml(departmentView.departmentName) + '</b><br/>' +
            escapeHtml(params[0].name) + ': <b>' + params[0].value + '</b> (' + departmentView.recordCount + ' kayıt)';
        }
      },
      xAxis: { type: 'value', min: 0, max: 5, interval: 1, name: 'Puan (1-5)', nameLocation: 'end' },
      yAxis: { type: 'category', inverse: true, data: COMPETENCY_LABELS.map(function (x) { return x[1]; }) },
      series: [{
        type: 'bar', barMaxWidth: 26,
        data: COMPETENCY_LABELS.map(function (x) { return Number(c[x[0]]); }),
        itemStyle: { color: COLOR_ABOVE, borderRadius: [0, 4, 4, 0] },
        label: { show: true, position: 'right', formatter: '{c}' }
      }]
    };
  }

  // ------------------------------------------------------------------------------------------------
  // 2) PASTA (halka): departmanlara göre çalışan sayısı  (GET /api/reports/company/headcount-by-department)
  // ------------------------------------------------------------------------------------------------
  function headcountPieOption(report) {
    // Çalışanı olmayan departman dilim üretmez; yine de toplam doğrudur.
    var slices = report.departments
      .filter(function (d) { return d.employeeCount > 0; })
      .map(function (d) { return { name: d.departmentName, value: d.employeeCount }; });
    return {
      aria: { enabled: true },
      title: { text: String(report.total), subtext: 'çalışan', left: '34%', top: '42%', textAlign: 'center',
               textStyle: { fontSize: 28 }, subtextStyle: { fontSize: 13 } },
      tooltip: {
        trigger: 'item',
        formatter: function (p) {
          return escapeHtml(p.name) + '<br/><b>' + p.value + '</b> kişi (%' + p.percent + ')';
        }
      },
      legend: { type: 'scroll', orient: 'vertical', right: 0, top: 'middle', itemWidth: 12, itemHeight: 12 },
      series: [{
        type: 'pie',
        radius: ['44%', '72%'],
        center: ['34%', '52%'],
        itemStyle: { borderColor: '#fff', borderWidth: 2, borderRadius: 4 },
        label: { show: false },                // adlar efsanede; dilim etiketleri küçük dilimlerde çakışır
        emphasis: { label: { show: true, formatter: '{c}', fontSize: 16, fontWeight: 'bold' } },
        data: slices
      }]
    };
  }

  // ------------------------------------------------------------------------------------------------
  // 3) ISI HARİTASI: aylık izin kullanım yoğunluğu  (GET /api/reports/.../leave-intensity)
  // ------------------------------------------------------------------------------------------------
  function leaveHeatmapOption(report) {
    var names = report.departments.map(function (d) { return d.name; });
    var max = Math.max(1, report.maxLeaveDays);   // visualMap max=0 olursa ölçek çöker
    // ECharts heatmap veri biçimi: [xSırası, ySırası, değer]; x = ay (0-11), y = departman sırası.
    var data = report.cells.map(function (c) {
      return {
        value: [c.month - 1, c.departmentIndex, c.leaveDays],
        label: { color: c.leaveDays > max * 0.55 ? '#ffffff' : '#222222' }   // koyu hücrede okunur etiket
      };
    });
    return {
      aria: { enabled: true },
      grid: { left: 12, right: 16, top: 12, bottom: 70, containLabel: true },
      tooltip: {
        position: 'top',
        formatter: function (p) {
          return escapeHtml(names[p.value[1]]) + ' · ' + MONTHS[p.value[0]] + '<br/><b>' +
            p.value[2] + '</b> iş günü onaylı izin';
        }
      },
      xAxis: { type: 'category', data: MONTHS, splitArea: { show: true } },
      yAxis: { type: 'category', data: names, inverse: true, splitArea: { show: true },
               axisLabel: { width: 130, overflow: 'truncate' } },
      visualMap: {
        min: 0, max: max, calculable: true, orient: 'horizontal', left: 'center', bottom: 6,
        text: ['çok', 'az'],
        inRange: { color: ['#f3f7fb', '#9ecae1', '#3182bd', '#08306b'] }
      },
      series: [{
        type: 'heatmap',
        data: data,
        label: { show: true, formatter: function (p) { return p.value[2] > 0 ? p.value[2] : ''; } },
        emphasis: { itemStyle: { shadowBlur: 8, shadowColor: 'rgba(0,0,0,0.35)' } }
      }]
    };
  }

  /** Isı haritası yüksekliği: departman sayısıyla büyür (okunabilir hücre yüksekliği). */
  function heatmapHeight(report) {
    return Math.max(240, 120 + 36 * report.departments.length);
  }

  return {
    MONTHS: MONTHS,
    escapeHtml: escapeHtml,
    weightedAverage: weightedAverage,
    performanceBarOption: performanceBarOption,
    competencyBarOption: competencyBarOption,
    headcountPieOption: headcountPieOption,
    leaveHeatmapOption: leaveHeatmapOption,
    heatmapHeight: heatmapHeight
  };
});
