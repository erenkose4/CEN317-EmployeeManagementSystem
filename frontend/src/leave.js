export const LEAVE_TYPES = [
  ['ANNUAL', 'Yıllık izin'],
  ['SICK', 'Hastalık izni'],
  ['UNPAID', 'Ücretsiz izin'],
  ['EXCUSE', 'Mazeret izni'],
];

const STATUS_META = {
  DRAFT: { label: 'Taslak', cls: 'bg-gray-100 text-gray-700' },
  PENDING_MANAGER_APPROVAL: { label: 'Yönetici Onayı Bekliyor', cls: 'bg-yellow-100 text-yellow-800' },
  PENDING_HR_APPROVAL: { label: 'İK Onayı Bekliyor', cls: 'bg-blue-100 text-blue-800' },
  APPROVED: { label: 'Onaylandı', cls: 'bg-green-100 text-green-800' },
  REJECTED: { label: 'Reddedildi', cls: 'bg-red-100 text-red-800' },
  CANCELLED: { label: 'İptal Edildi', cls: 'bg-gray-200 text-gray-600' },
};

const workDateFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Istanbul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
});

export function leaveTypeLabel(type) {
  return LEAVE_TYPES.find(([value]) => value === type)?.[1] ?? type;
}

export function leaveStatusMeta(status) {
  return STATUS_META[status] ?? { label: status, cls: 'bg-gray-100 text-gray-700' };
}

export function leaveToday() {
  const { year, month, day } = Object.fromEntries(
    workDateFormatter.formatToParts(new Date()).map(({ type, value }) => [type, value]),
  );
  return `${year}-${month}-${day}`;
}
