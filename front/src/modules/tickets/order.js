import { formatTime, statusLabels } from '../../api/labels.js';

export const toOrder = item => ({
  id: String(item.orderId), problem: item.problem,
  roomId: String(item.roomId), computerNumber: item.computerNumber,
  phone: item.userPhone, email: item.userEmail, attachment: item.attachmentId,
  status: statusLabels[item.status] ?? item.status,
  ownerId: item.adminId == null ? null : String(item.adminId), owner: item.userName ?? item.adminName,
  time: formatTime(item.submitTime), completed: item.completeTime ? formatTime(item.completeTime) : '',
  remark: item.remark,
  location: [item.buildingName, item.roomName, String(item.computerNumber).padStart(3, '0') + ' 号机'].filter(Boolean).join(' / ')
});
