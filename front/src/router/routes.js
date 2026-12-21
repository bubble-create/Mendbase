export const adminPages = {
  workbench: '工作台',
  orders: '工单中心',
  locations: '设备管理',
  admins: '团队成员'
};

export const deviceKeys = ['buildingId', 'roomId', 'computerNumber'];

export function resolveAdminPage(hash, session) {
  const page = hash === '#orders/completed' ? 'orders' : hash.slice(1);
  if (!session) return 'login';
  return Object.hasOwn(adminPages, page) && (page !== 'admins' || session.role === 'SUPER_ADMIN') ? page : 'workbench';
}
