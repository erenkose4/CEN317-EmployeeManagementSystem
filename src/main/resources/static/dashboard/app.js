/**
 * Dashboard bağlama kodu: API'den fetch ile veri çeker, charts.js'in ürettiği seçeneklerle ECharts'a çizdirir.
 *
 * KİMLİK DOĞRULAMA: Sayfa Spring Boot ile aynı origin üzerinde sunulur.
 * Oturum çerezi fetch ile gönderilir. Oturum sona erdiğinde giriş ekranına yönlendirilir.
 * Yazma ve çıkış işlemlerinde ortak auth.js CSRF tokenını gönderir.
 *
 * YETKİ: Hangi grafiğin hangi uç noktadan çekileceği /api/me'deki İZİNLERE göre seçilir. Bu yalnızca kullanıcı
 * deneyimidir; gerçek yetki kontrolü sunucudadır: izni olmayan bir uç noktaya fetch yapılırsa 403 döner ve
 * aşağıda kullanıcıya gösterilir.
 */
(function () {
  'use strict';

  var C = window.EmsCharts;
  var $ = function (id) { return document.getElementById(id); };

  // ---------------------------------------------------------------------------------------- API
  function ApiError(status, message) {
    this.name = 'ApiError';
    this.status = status;
    this.message = message;
  }
  ApiError.prototype = Object.create(Error.prototype);

  async function api(path) {
    var res;
    try {
      res = await fetch(path, { headers: { Accept: 'application/json' }, credentials: 'same-origin' });
    } catch (e) {
      throw new ApiError(0, 'Sunucuya ulaşılamadı');
    }
    if (res.status === 401) { window.location.replace('/login.html?expired'); throw new ApiError(401, 'Oturum gerekli: lütfen giriş yapın'); }
    if (res.status === 403) { throw new ApiError(403, 'Bu veriyi görme yetkiniz yok'); }
    if (!res.ok) {
      var message = 'Beklenmeyen hata (' + res.status + ')';
      try {
        var body = await res.json();
        if (body && body.error) { message = body.error; }
      } catch (ignored) { /* gövde JSON değil */ }
      throw new ApiError(res.status, message);
    }
    return res.json();
  }

  function query(params) {
    var q = Object.keys(params).filter(function (k) { return params[k] != null; })
      .map(function (k) { return encodeURIComponent(k) + '=' + encodeURIComponent(params[k]); }).join('&');
    return q ? '?' + q : '';
  }

  // ---------------------------------------------------------------------------------------- kart yaşam döngüsü
  function createCard(id) {
    var el = $(id + '-chart');
    var chart = echarts.init(el);
    if (typeof ResizeObserver !== 'undefined') {
      new ResizeObserver(function () { chart.resize(); }).observe(el);
    }
    return { id: id, el: el, status: $(id + '-status'), chart: chart, token: 0 };
  }

  function setStatus(card, text, isError) {
    card.status.textContent = text;                       // textContent: dış veri HTML olarak yorumlanmaz
    card.status.className = 'status' + (isError ? ' error' : '');
  }

  /**
   * Veriyi çeker ve çizer. Kullanıcı yıl/dönem seçimini hızlı değiştirirse geç dönen ESKİ yanıtın yenisini
   * ezmemesi için her çağrı bir jeton alır; yalnızca en son çağrının sonucu uygulanır.
   */
  async function load(card, fetcher, render, isEmpty) {
    var token = ++card.token;
    setStatus(card, 'Yükleniyor…', false);
    try {
      var data = await fetcher();
      if (token !== card.token) { return; }
      if (isEmpty(data)) {
        card.chart.clear();
        setStatus(card, 'Bu seçim için veri yok', false);
        return;
      }
      render(data);
      setStatus(card, '', false);
    } catch (e) {
      if (token !== card.token) { return; }
      card.chart.clear();
      setStatus(card, e && e.message ? e.message : 'Bilinmeyen hata', true);
    }
  }

  // ---------------------------------------------------------------------------------------- ekran
  function fillYears(select, defaultYear) {
    var now = new Date().getFullYear();
    [now, now - 1, now - 2].forEach(function (y) {
      var option = document.createElement('option');
      option.value = String(y);
      option.textContent = String(y);
      select.appendChild(option);
    });
    select.value = String(defaultYear);
  }

  function showNotice(text) {
    var notice = $('notice');
    notice.textContent = text;
    notice.hidden = false;
  }

  async function init() {
    if (typeof echarts === 'undefined') {
      showNotice('Grafik kütüphanesi (ECharts) yüklenemedi.');
      return;
    }
    var me;
    try {
      me = await api('/api/me');
    } catch (e) {
      showNotice(e.message);
      return;
    }
    $('who').textContent = me.fullName + ' (' + me.roles.join(', ') + ')';

    // Kapsam seçimi: şirket geneli (İK) veya yalnızca yönettiği departman (departman yöneticisi).
    var has = function (permission) { return me.permissions.indexOf(permission) >= 0; };
    var scope;
    if (has('REPORT_COMPANY')) {
      scope = { kind: 'company' };
    } else if (has('REPORT_DEPARTMENT') && me.managedDepartmentId != null) {
      scope = { kind: 'department', id: me.managedDepartmentId };
    } else {
      showNotice('Raporları görüntüleme yetkiniz yok.');
      $('dashboard').hidden = true;
      return;
    }
    $('dashboard').hidden = false;
    $('scope').textContent = scope.kind === 'company' ? 'Şirket geneli' : 'Departmanınız';

    var now = new Date().getFullYear();
    fillYears($('performance-year'), now - 1);   // bu yılın YILLIK değerlendirmesi henüz yoktur
    fillYears($('leave-year'), now);

    var performance = createCard('performance');
    var leave = createCard('leave');
    var headcount = scope.kind === 'company' ? createCard('headcount') : null;
    if (!headcount) {
      $('headcount-card').hidden = true;         // şirket geneli çalışan dağılımı yalnızca İK'ya açıktır
    } else {
      $('headcount-card').hidden = false;
    }

    function loadPerformance() {
      var params = { year: $('performance-year').value, period: $('performance-period').value };
      var url = scope.kind === 'company'
        ? '/api/reports/company/performance-by-department' + query(params)
        : '/api/reports/departments/' + encodeURIComponent(scope.id) + '/performance' + query(params);
      return load(performance, function () { return api(url); }, function (report) {
        // Şirket geneli: departmanları karşılaştıran çubuk. Departman: kendi 5 yetkinlik ortalaması.
        performance.chart.setOption(scope.kind === 'company'
          ? C.performanceBarOption(report)
          : C.competencyBarOption(report.departments[0]), true);
      }, function (report) { return report.departments.length === 0; });
    }

    function loadLeave() {
      var params = { year: $('leave-year').value };
      var url = scope.kind === 'company'
        ? '/api/reports/company/leave-intensity' + query(params)
        : '/api/reports/departments/' + encodeURIComponent(scope.id) + '/leave-intensity' + query(params);
      return load(leave, function () { return api(url); }, function (report) {
        leave.el.style.height = C.heatmapHeight(report) + 'px';
        leave.chart.resize();
        leave.chart.setOption(C.leaveHeatmapOption(report), true);
      }, function (report) { return report.departments.length === 0; });
    }

    function loadHeadcount() {
      return load(headcount, function () { return api('/api/reports/company/headcount-by-department'); },
        function (report) { headcount.chart.setOption(C.headcountPieOption(report), true); },
        function (report) { return report.total === 0; });
    }

    $('performance-year').addEventListener('change', loadPerformance);
    $('performance-period').addEventListener('change', loadPerformance);
    $('leave-year').addEventListener('change', loadLeave);

    // Üç grafik bağımsız yüklenir: biri hata verirse diğerleri etkilenmez.
    await Promise.all([loadPerformance(), loadLeave(), headcount ? loadHeadcount() : Promise.resolve()]);
  }

  // Betik DOM hazır olduktan sonra yüklenirse (ör. dinamik yükleme) DOMContentLoaded bir daha tetiklenmez.
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
