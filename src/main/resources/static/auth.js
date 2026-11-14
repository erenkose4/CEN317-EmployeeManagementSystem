(function () {
  'use strict';
  async function csrf() {
    const res = await fetch('/api/csrf', {credentials: 'same-origin', cache: 'no-store'});
    if (!res.ok) throw new Error('Güvenlik doğrulaması alınamadı.');
    return res.json();
  }
  async function request(path, options = {}) {
    const headers = {Accept: 'application/json', ...options.headers};
    const method = options.method || 'GET';
    if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
      const token = await csrf(); headers[token.headerName] = token.token;
    }
    const res = await fetch(path, {...options, method, headers, credentials: 'same-origin', cache: 'no-store'});
    if (res.status === 401 && path !== '/login') {
      location.replace('/login.html?expired'); throw new Error('Lütfen yeniden giriş yapın.');
    }
    let data; try { data = await res.json(); } catch (_) { data = {}; }
    if (!res.ok) throw new Error(data.error || 'İşlem tamamlanamadı (' + res.status + ').');
    return data;
  }
  window.EmsApi = {request};
  document.addEventListener('DOMContentLoaded', function () {
    document.querySelectorAll('[data-logout]').forEach(button => button.addEventListener('click', async () => {
      button.disabled = true;
      try { await request('/logout', {method: 'POST'}); location.replace('/login.html?logout'); }
      catch (e) { button.disabled = false; alert(e.message); }
    }));
    const form = document.getElementById('login-form');
    if (!form) return;
    const message = document.getElementById('login-message');
    if (location.search.includes('expired')) message.textContent = 'Oturumunuz sona erdi. Lütfen yeniden giriş yapın.';
    if (location.search.includes('logout')) message.textContent = 'Güvenli çıkış yaptınız.';
    form.addEventListener('submit', async event => {
      event.preventDefault(); const button = form.querySelector('button'); button.disabled = true;
      try {
        await request('/login', {method: 'POST', headers: {'Content-Type': 'application/x-www-form-urlencoded'},
          body: new URLSearchParams(new FormData(form))});
        location.replace('/app.html');
      } catch (e) { message.textContent = e.message; button.disabled = false; }
    });
  });
})();
