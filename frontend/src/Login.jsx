import { useState } from 'react';

export default function Login({ onLogin, loading, error }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  const handleSubmit = (event) => {
    event.preventDefault();
    onLogin({ email, password });
  };

  return (
    <main className="min-h-screen flex items-center justify-center bg-gray-100 p-4">
      <section className="max-w-md w-full bg-white rounded-xl shadow-lg p-8 border border-gray-200">
        <div className="text-center mb-8">
          <h1 className="text-3xl font-bold text-gray-800">Personel Takip</h1>
          <p className="text-gray-500 text-sm mt-2">Kurumsal hesabınızla giriş yapın</p>
        </div>
        <form onSubmit={handleSubmit} className="space-y-5">
          <label className="block text-sm font-medium text-gray-700">
            E-posta adresi
            <input type="email" required autoComplete="username" value={email}
              onChange={(event) => setEmail(event.target.value)}
              className="mt-1 w-full px-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-indigo-500 outline-none" />
          </label>
          <label className="block text-sm font-medium text-gray-700">
            Şifre
            <input type="password" required autoComplete="current-password" value={password}
              onChange={(event) => setPassword(event.target.value)}
              className="mt-1 w-full px-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-indigo-500 outline-none" />
          </label>
          {error && <p role="alert" className="text-sm text-red-700 bg-red-50 p-3 rounded-lg">{error}</p>}
          <button disabled={loading} type="submit"
            className="w-full bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white font-semibold py-2 px-4 rounded-lg">
            {loading ? 'Giriş yapılıyor…' : 'Giriş Yap'}
          </button>
        </form>
        <p className="mt-6 text-xs text-gray-500">Hesabınız yoksa şirket yöneticinizden erişim isteyin.</p>
      </section>
    </main>
  );
}
