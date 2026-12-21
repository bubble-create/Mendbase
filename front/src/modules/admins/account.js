export const toAdmin = item => ({
  id: String(item.adminId), name: item.adminName, phone: item.adminPhone,
  email: item.adminEmail, role: item.role
});
