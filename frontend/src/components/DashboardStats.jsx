export default function DashboardStats({ employees, requests }) {
  const totalEmployees = employees.length;
  const pendingRequests = requests.filter(r => ['PENDING_MANAGER_APPROVAL', 'PENDING_HR_APPROVAL', 'Beklemede'].includes(r.status)).length;
  const scoredEmployees = employees.filter((employee) => Number.isFinite(employee.performance));
  const avgPerformance = Math.round(
    scoredEmployees.reduce((acc, curr) => acc + curr.performance, 0) / (scoredEmployees.length || 1)
  );

  return (
    <div className="grid grid-cols-1 md:grid-cols-3 gap-6 mb-6">
      <div className="bg-white p-6 rounded-xl shadow-sm border border-gray-200 flex items-center justify-between">
        <div>
          <p className="text-sm font-medium text-gray-500">Toplam Personel</p>
          <h4 className="text-2xl font-bold text-gray-800 mt-1">{totalEmployees}</h4>
        </div>
        <div className="w-12 h-12 bg-indigo-50 text-indigo-600 rounded-lg flex items-center justify-center text-xl font-bold">
          👥
        </div>
      </div>

      <div className="bg-white p-6 rounded-xl shadow-sm border border-gray-200 flex items-center justify-between">
        <div>
          <p className="text-sm font-medium text-gray-500">Bekleyen İzin Talepleri</p>
          <h4 className="text-2xl font-bold text-gray-800 mt-1">{pendingRequests}</h4>
        </div>
        <div className="w-12 h-12 bg-yellow-50 text-yellow-600 rounded-lg flex items-center justify-center text-xl font-bold">
          ⏳
        </div>
      </div>

      <div className="bg-white p-6 rounded-xl shadow-sm border border-gray-200 flex items-center justify-between">
        <div>
          <p className="text-sm font-medium text-gray-500">Ortalama Performans</p>
          <h4 className="text-2xl font-bold text-gray-800 mt-1">%{avgPerformance}</h4>
        </div>
        <div className="w-12 h-12 bg-green-50 text-green-600 rounded-lg flex items-center justify-center text-xl font-bold">
          📈
        </div>
      </div>
    </div>
  );
}
