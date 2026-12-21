export const statusLabels = { OPEN: '待接单', ACCEPTED: '处理中', COMPLETED: '已完成' };
export const roleLabels = { SUPER_ADMIN: '超级管理员', ADMIN: '管理员' };

export function formatTime(value) {
  if (!value) return '—';
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}
