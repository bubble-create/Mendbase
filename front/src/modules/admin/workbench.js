const seatPageSize = 48;
const statuses = ['全部', '待接单', '处理中'];
const seatNumber = number => String(number).padStart(2, '0');

export function workbenchPage({ buildings, rooms, orders, roomId, selectedSeat, seatPage, queueFilter, limited, loading, escape, pill }) {
  const room = rooms.find(item => item.id === roomId);
  const directory = rooms.map(item => {
    const building = buildings.find(entry => entry.id === item.buildingId);
    return `<option value="${item.id}" ${item.id === roomId ? 'selected' : ''}>${escape([building?.name, item.name].filter(Boolean).join(' / '))}</option>`;
  }).join('');
  const head = `<header class="page-head"><div><div class="workbench-heading"><h1>维修工作台</h1>
    ${room ? `<select id="workbench-room" aria-label="切换机房">${directory}</select>` : ''}</div>
    ${room ? `<p class="muted">${room.computerTotal} 个机位 · ${room.unavailable} 张未完工单</p>` : ''}</div>
    <button type="button" data-action="history">完工记录</button></header>`;
  if (!room) return head + (loading ? '' : '<p class="empty">暂无可查看的机房。<a class="text-link" href="#locations">前往设备管理</a></p>');

  const queue = orders.filter(order => order.roomId === roomId && order.status !== '已完成');
  const bySeat = new Map(queue.map(order => [order.computerNumber, order]));
  const selected = bySeat.get(selectedSeat);
  const totalPages = Math.ceil(room.computerTotal / seatPageSize);
  const firstSeat = seatStart(seatPage);
  const lastSeat = Math.min(room.computerTotal, seatPage * seatPageSize);
  const seats = [];
  for (let number = firstSeat; number <= lastSeat; number++) {
    if ((number - firstSeat) % 8 === 4) seats.push('<span class="aisle" aria-hidden="true"></span>');
    const status = bySeat.get(number)?.status;
    seats.push(`<button type="button" class="seat" data-action="seat" data-id="${number}" data-status="${escape(status)}"
      aria-pressed="${number === selectedSeat}" aria-label="${number} 号机，${status || '无可见未完工单'}">
      <span class="seat-screen">${seatNumber(number)}</span></button>`);
  }
  const counts = statuses.map(status => queue.filter(order => status === '全部' || status === order.status).length);
  const tickets = queue.filter(order => queueFilter === '全部' || queueFilter === order.status);
  const details = selected
    ? `<div><h3>${seatNumber(selectedSeat)} 号机 <span>${escape(selected.problem)}</span></h3>
        <p class="muted">#${selected.id} · ${escape(selected.time)} · ${pill(selected.status)}</p></div>
       <button class="primary" type="button" data-action="order" data-id="${selected.id}">查看工单</button>`
    : `<div><h3>${seatNumber(selectedSeat)} 号机</h3><p class="muted">当前无可见未完工单。</p></div>`;

  return head + `<div class="workbench">
    <section aria-labelledby="seat-title">
      <div class="section-heading"><h2 id="seat-title">机位分布</h2>
        <div class="seat-legend">${pill('无可见工单')}${pill('待接单')}${pill('处理中')}</div></div>
      <div class="floor"><div class="desk">讲台</div><div class="seat-grid">${seats.join('')}</div></div>
      <div class="seat-caption muted"><span>按编号示意排列${limited ? '，仅标记当前账号可查看的工单' : ''}</span>
        ${totalPages > 1 ? `<div class="seat-pagination">
          <button type="button" data-action="seat-page" data-id="${seatPage - 1}" ${seatPage <= 1 ? 'disabled' : ''}>上一组</button>
          <span>${firstSeat}–${lastSeat}</span>
          <button type="button" data-action="seat-page" data-id="${seatPage + 1}" ${seatPage >= totalPages ? 'disabled' : ''}>下一组</button>
        </div>` : ''}</div>
      <div class="seat-detail">${details}</div>
    </section>
    <section class="workbench-queue" aria-labelledby="queue-title">
      <div class="section-heading"><h2 id="queue-title">当前工单</h2><button class="text-link" type="button" data-action="retry">刷新</button></div>
      <div class="tabs" aria-label="筛选当前工单">${statuses.map((status, index) =>
        `<button type="button" data-action="queue-filter" data-value="${status}" aria-pressed="${status === queueFilter}">${status}<span class="count">${counts[index]}</span></button>`).join('')}</div>
      <div class="queue-list">${tickets.map(order => `<button type="button" class="queue-ticket" data-action="locate-order" data-id="${order.id}" aria-pressed="${order.computerNumber === selectedSeat}">
        <span class="ticket-title"><strong>${seatNumber(order.computerNumber)} 号</strong><span>${escape(order.problem)}</span>${pill(order.status)}</span>
        <span class="ticket-meta"><span>#${order.id}　${escape(order.owner || '等待接单')}</span><span>${escape(order.time)}</span></span>
      </button>`).join('') || '<p class="empty">当前没有符合条件的工单。</p>'}</div>
      <a class="queue-more text-link" href="#orders">查看全部工单 <span aria-hidden="true">›</span></a>
    </section>
  </div>`;
}

export function pageForSeat(number) {
  return Math.ceil(number / seatPageSize);
}

export function seatStart(page) {
  return (page - 1) * seatPageSize + 1;
}
