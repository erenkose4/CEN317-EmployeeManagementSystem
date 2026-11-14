import React, { useState } from 'react';

export default function Login({ onLogin, employees }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  const handleSubmit = (e) => {
    e.preventDefault();

    const user = employees.find(
      (emp) => emp.email === email && emp.password === password
    );

    if (user) {
      onLogin(user);
    } else {
      alert('Hatalı e-posta veya şifre!');
    }
  };

  return (
    <div className="min-h-screen flex items-center justify-center bg-gray-100 p-4">
      <div className="max-w-md w-full bg-white rounded-xl shadow-lg p-8 border border-gray-200">
        <div className="text-center mb-8">
          <h2 className="text-3xl font-bold text-gray-800">Personel Takip</h2>
          <p className="text-gray-500 text-sm mt-2">Lütfen hesabınıza giriş yapın</p>
        </div>

        <form onSubmit={handleSubmit} className="space-y-5">
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">
              E-posta Adresi
            </label>
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="yonetici@sirket.com"
              className="w-full px-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-indigo-500 outline-none"
            />
          </div>

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">
              Şifre
            </label>
            <input
              type="password"
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="123"
              className="w-full px-4 py-2 border border-gray-300 rounded-lg focus:ring-2 focus:ring-indigo-500 outline-none"
            />
          </div>

          <button
            type="submit"
            className="w-full bg-indigo-600 hover:bg-indigo-700 text-white font-semibold py-2 px-4 rounded-lg shadow-md transition-all cursor-pointer"
          >
            Giriş Yap
          </button>
        </form>

        <div className="mt-6 p-4 bg-gray-50 rounded-lg text-xs text-gray-600 space-y-1 border border-gray-200">
          <p className="font-semibold text-gray-700 mb-1">🔑 Deneyebileceğiniz Hesaplar (Şifre: 123):</p>
          <p>• <span className="font-medium">Yönetici:</span> yonetici@sirket.com</p>
          <p>• <span className="font-medium">İnsan Kaynakları:</span> ik@sirket.com</p>
          <p>• <span className="font-medium">Personel:</span> personel@sirket.com</p>
        </div>
      </div>
    </div>
  );
}