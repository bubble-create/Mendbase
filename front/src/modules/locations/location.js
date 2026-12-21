export const toBuilding = item => ({ id: String(item.buildingId), name: item.buildingName });
export const toRoom = item => ({
  id: String(item.roomId), buildingId: String(item.buildingId), name: item.roomName,
  computerTotal: item.computerTotal, available: item.computerEnable, unavailable: item.computerDisable
});
