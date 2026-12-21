import { Client } from '@stomp/stompjs';
import '../../styles/admin.css';
import { listAll, request } from '../../api/http.js';
import { roleLabels } from '../../api/labels.js';
import { adminPages as pages, resolveAdminPage } from '../../router/routes.js';
import { login, readSession, saveSession } from '../auth/session.js';
import { toOrder } from '../tickets/order.js';
import { toAdmin } from '../admins/account.js';
import { toBuilding, toRoom } from '../locations/location.js';
import { brand } from '../brand.js';
import { pageForSeat, seatStart, workbenchPage } from './workbench.js';

const app = document.querySelector('#app');
const dialog = document.querySelector('#editor');
const notice = document.querySelector('#notice');
const statusList = ['待接单', '处理中', '已完成'];

let buildings = [];
let rooms = [];
let orders = [];
let admins = [];
let session = readSession();
let currentPage = '';
let currentRoute = '';
let filter = '全部';
let query = '';
let buildingId = null;
let workbenchRoomId = null;
let selectedSeat = 1;
let seatPage = 1;
let queueFilter = '全部';
let noticeTimer;
let listController;
let listLoading = false;
let listError = '';
let loginError = '';
let pageNumber = 1;
let sessionTimer;
let attachmentUrl = null;
let activeOrder = null;
let notificationClient;
let queueRefreshTimer;
const newOrders = new Set();

const escape = value => String(value ?? '').replace(/[&<>"']/g, character => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
}[character]));
const byId = (items, id) => items.find(item => item.id === id);
const pill = status => `<span class="pill" data-status="${escape(status)}">${escape(status)}</span>`;
const action = (name, label, id = '', style = '') =>
  `<button type="button" class="${style}" data-action="${name}" data-id="${id}">${label}</button>`;

function flash(message) {
  document.querySelector('.notice-dismiss').hidden = false;
  notice.textContent = message;
  clearTimeout(noticeTimer);
  noticeTimer = setTimeout(clearNotice, 1500);
}

function clearNotice() {
  clearTimeout(noticeTimer);
  notice.textContent = '';
  document.querySelector('.notice-dismiss').hidden = true;
}

const showsOrders = () => currentPage === 'orders' || currentPage === 'workbench';

function refreshQueue() {
  if (!showsOrders()) return;
  clearTimeout(queueRefreshTimer);
  queueRefreshTimer = setTimeout(() => {
    if (showsOrders()) loadPage({ background: true });
  }, 150);
}

function setSession(value, message = '') {
  clearTimeout(sessionTimer);
  clearTimeout(queueRefreshTimer);
  notificationClient?.deactivate();
  notificationClient = undefined;
  newOrders.clear();
  session = value;
  saveSession(value);
  loginError = message;
  if (value) {
    sessionTimer = setTimeout(() => setSession(null, '登录已过期，请重新登录。'), Math.max(0, value.expiresAt - Date.now()));
  }
  if (value) {
    const url = new URL('/ws', location.origin);
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
    const client = new Client({
      brokerURL: url.href,
      connectHeaders: { Authorization: 'Bearer ' + value.accessToken },
      reconnectDelay: 5000,
      connectionTimeout: 10000,
      onConnect: () => {
        client.subscribe('/topic/receiveOrder', message => {
          if (notificationClient !== client || !/^\d+$/.test(message.body)) return;
          newOrders.add(message.body);
          renderNewOrders();
          refreshQueue();
        });
        client.subscribe('/topic/orderQueueChanged', () => {
          if (notificationClient === client) refreshQueue();
        });
        if (notificationClient === client) refreshQueue();
      }
    });
    notificationClient = client;
    client.activate();
  }
  if (!value) {
    listController?.abort();
    buildings = rooms = orders = admins = [];
    buildingId = null;
    workbenchRoomId = null;
    selectedSeat = seatPage = 1;
    queueFilter = '全部';
    clearNotice();
  }
  route();
}

async function authorized(path, options = {}) {
  const currentSession = session;
  try {
    return await request(path, { ...options, token: currentSession?.accessToken });
  } catch (error) {
    if (error.status === 401 && session && session === currentSession) setSession(null, '登录已过期，请重新登录。');
    throw error;
  }
}

function loadList(path, query, signal) {
  return listAll((params, abort) => authorized(path, { query: params, signal: abort }), query, signal);
}

async function loadPage({ background = false } = {}) {
  if (!session) return;
  listController?.abort();
  const controller = new AbortController();
  listController = controller;
  const { signal } = controller;
  const notifiedOrders = [...newOrders];
  listLoading = !background || listLoading;
  listError = '';
  if (!background) render();
  try {
    if (showsOrders()) {
      const workbench = currentPage === 'workbench';
      const [active, history] = await Promise.all([
        loadList('/orders', { history: false }, signal),
        workbench ? [] : loadList('/orders', { history: true }, signal),
        workbench ? loadDirectory(signal) : undefined
      ]);
      if (!signal.aborted) {
        orders = [...active, ...history].map(toOrder);
        notifiedOrders.forEach(id => newOrders.delete(id));
        if (workbench) {
          const room = byId(rooms, workbenchRoomId);
          if (!room) {
            workbenchRoomId = orders.find(order => byId(rooms, order.roomId))?.roomId ?? rooms[0]?.id ?? null;
            selectSeat(orders.find(order => order.roomId === workbenchRoomId)?.computerNumber ?? 1);
          } else if (selectedSeat > room.computerTotal) {
            selectSeat(room.computerTotal);
          }
        }
        if (activeOrder && dialog.open && dialog.querySelector('[data-order-detail]:not([aria-busy="true"])')) {
          const updated = byId(orders, activeOrder.id);
          if (!updated) {
            dialog.close();
            listError = '这张工单已由其他管理员接单，或已被移除。';
          } else if (updated.status !== activeOrder.status || updated.ownerId !== activeOrder.ownerId) {
            showOrder(updated);
          }
        }
      }
    } else if (currentPage === 'admins') {
      const list = await loadList('/admins', {}, signal);
      if (!signal.aborted) admins = list.map(toAdmin);
    } else {
      await loadDirectory(signal);
    }
  } catch (error) {
    if (!signal.aborted && session) listError = error.message;
  } finally {
    if (!signal.aborted) {
      listLoading = false;
      render();
    }
  }
}

async function loadDirectory(signal) {
  const [locations, roomList] = await Promise.all([
    loadList('/buildings', {}, signal), loadList('/rooms', {}, signal)
  ]);
  if (signal.aborted) return;
  buildings = locations.map(toBuilding);
  rooms = roomList.map(toRoom);
  if (!byId(buildings, buildingId)) buildingId = buildings[0]?.id ?? null;
}

function selectSeat(number) {
  selectedSeat = number;
  seatPage = pageForSeat(number);
}

function route() {
  const page = location.hash.slice(1);
  const destination = resolveAdminPage(location.hash, session);
  const routeKey = destination === 'orders' && page === 'orders/completed' ? page : destination;
  if (page !== routeKey) location.hash = routeKey;
  if (currentRoute === routeKey) return;
  currentRoute = routeKey;
  query = '';
  filter = routeKey === 'orders/completed' ? '已完成' : '全部';
  pageNumber = 1;
  if (dialog.open) dialog.close();
  currentPage = destination;
  if (destination === 'login') render();
  else loadPage();
}

function loginPage() {
  return `<main class="login">
    <section class="login-main">${brand}
      <form class="login-form" id="login-form">
        <header><h1>登录工作台</h1><p class="muted">设备维修与工单协作</p></header>
        <label>手机号<input name="phone" type="tel" autocomplete="username" inputmode="numeric" maxlength="11" required></label>
        <label>密码<input name="password" type="password" autocomplete="current-password" maxlength="72" required></label>
        <p id="login-error" class="error" role="alert" ${loginError ? '' : 'hidden'}>${escape(loginError)}</p>
        <button class="primary" type="submit">登录</button>
      </form>
    </section>
  </main>`;
}

function render() {
  if (currentPage === 'login') {
    app.innerHTML = loginPage();
    return;
  }
  const focus = app.contains(document.activeElement) ? document.activeElement : null;
  const name = byId(admins, String(session.adminId))?.name ?? roleLabels[session.role];
  app.innerHTML = `<div class="shell">
    <header class="masthead"><div class="masthead-inner"><a href="#workbench" aria-label="Mendbase 工作台">${brand}</a>
      <nav class="navigation" aria-label="主导航">${navigation()}</nav>
      <div class="account">
        <details><summary>${escape(name)}</summary><div class="nav-menu"><small>${escape(session.phone)}</small>${action('logout', '退出登录')}</div></details>
      </div>
    </div></header>
    <main class="workspace"><div class="workspace-inner">
      <div id="order-notifications" aria-live="polite"></div>
      ${listLoading ? '<p class="page-feedback" role="status">正在加载数据…</p>' : ''}
      ${listError ? `<p class="page-feedback error" role="alert">${escape(listError)} ${action('retry', '重试')}</p>` : ''}
      ${({ workbench: renderWorkbench, orders: ordersPage, admins: adminsPage, locations: locationsPage })[currentPage]()}</div></main>
  </div>`;
  if (focus?.id) document.getElementById(focus.id)?.focus({ preventScroll: true });
  if (focus?.dataset.action) {
    [...app.querySelectorAll('[data-action]')].find(element =>
      element.dataset.action === focus.dataset.action && element.dataset.id === focus.dataset.id &&
      element.dataset.value === focus.dataset.value)?.focus({ preventScroll: true });
  }
  renderNewOrders();
}

function navigation() {
  const link = (key, label = pages[key]) =>
    `<a href="#${key}" ${key === currentRoute ? 'aria-current="page"' : ''}>${label}</a>`;
  return `${link('workbench')}
    <details><summary class="${currentPage === 'orders' ? 'nav-active' : ''}">${pages.orders}</summary>
      <div class="nav-menu">${link('orders', '全部工单')}${link('orders/completed', '完工记录')}</div></details>
    <details><summary class="${currentPage === 'locations' ? 'nav-active' : ''}">${pages.locations}</summary>
      <div class="nav-menu">${link('locations', '楼栋与机房')}</div></details>
    ${session.role === 'SUPER_ADMIN' ? link('admins') : ''}`;
}

function renderWorkbench() {
  return workbenchPage({ buildings, rooms, orders, roomId: workbenchRoomId, selectedSeat, seatPage, queueFilter,
    limited: session.role !== 'SUPER_ADMIN', loading: listLoading, escape, pill });
}

function renderNewOrders() {
  const box = document.querySelector('#order-notifications');
  if (box) box.innerHTML = newOrders.size ? `<p class="page-feedback">有 ${newOrders.size} 张新工单。
    ${action('open-new-orders', showsOrders() ? '刷新工单' : '查看工单')}</p>` : '';
}

function head(title, description, button = '') {
  return `<header class="page-head"><div><h1>${title}</h1><p class="muted">${description}</p></div>${button}</header>`;
}

function search(label) {
  return `<input id="search" type="search" aria-label="${label}" placeholder="${label}" value="${escape(query)}">`;
}

function table(headers, rows, empty) {
  if (!rows.length) return `<p class="empty">${empty}</p>`;
  return `<div class="table-wrap" tabindex="0" role="region" aria-label="数据表格"><table>
    <thead><tr>${headers.map(header => `<th scope="col">${header}</th>`).join('')}</tr></thead>
    <tbody>${rows.map(cells => `<tr>${cells.map(cell => `<td>${cell}</td>`).join('')}</tr>`).join('')}</tbody></table></div>`;
}

const orderLocation = order => order.location;

function matches(...values) {
  return values.join(' ').toLowerCase().includes(query.trim().toLowerCase());
}

const pageSize = 20;
const pageItems = items => items.slice((pageNumber - 1) * pageSize, pageNumber * pageSize);
function listFooter(total, unit) {
  const pages = Math.max(1, Math.ceil(total / pageSize));
  return `<footer class="footer muted list-footer"><span>共 ${total} ${unit}</span>${pages > 1 ?
    `<span>${pageNumber > 1 ? action('list-page', '上一页', pageNumber - 1) : ''} 第 ${pageNumber} / ${pages} 页 ${pageNumber < pages ? action('list-page', '下一页', pageNumber + 1) : ''}</span>` : ''}</footer>`;
}

function orderRows() {
  const visible = orders.filter(order =>
    (filter === '全部' || order.status === filter) && matches(order.id, order.problem, orderLocation(order)));
  pageNumber = Math.min(pageNumber, Math.max(1, Math.ceil(visible.length / pageSize)));
  const rows = pageItems(visible).map(order => [
    `<strong class="code">#${order.id}</strong>`,
    `<strong>${escape(order.problem)}</strong><br><small>${escape(orderLocation(order))}</small>`,
    pill(order.status),
    `<span class="code">${escape(order.time)}</span>`,
    `<div class="actions">${action('order', '查看', order.id)}</div>`
  ]);
  return table(['单号', '故障与位置', '状态', '报修时间', '操作'], rows, '没有符合条件的工单。试试切换状态或清除搜索。') +
    listFooter(visible.length, '条工单');
}

function ordersPage() {
  const description = session.role === 'SUPER_ADMIN' ? '查看全部待接单、处理中和已完成的工单。' : '查看待接单工单和自己接过的工单。';
  return `${head('工单中心', description, action('retry', '刷新工单'))}
    <section class="panel" aria-label="工单列表"><div class="toolbar">
      <div class="tabs" aria-label="按状态筛选">${['全部', ...statusList].map(status =>
        `<button type="button" data-action="filter" data-value="${status}" aria-pressed="${status === filter}">${status}<span class="count">${orders.filter(order => status === '全部' || order.status === status).length}</span></button>`).join('')}</div>
      ${search('搜索工单、故障或位置')}</div><div id="results">${orderRows()}</div>
    </section>`;
}

function adminRows() {
  const visible = admins.filter(admin => matches(admin.name, admin.phone, admin.email, roleLabels[admin.role]));
  pageNumber = Math.min(pageNumber, Math.max(1, Math.ceil(visible.length / pageSize)));
  return table(['姓名', '手机号', '邮箱', '角色', '操作'], pageItems(visible).map(admin => [
    `<strong>${escape(admin.name)}</strong>`,
    `<span class="code">${escape(admin.phone)}</span>`,
    escape(admin.email), pill(roleLabels[admin.role]),
    `<div class="actions">${action('admin', '编辑', admin.id)}${admin.id === String(session.adminId) ? '' : action('delete-admin', '删除', admin.id, 'danger')}</div>`
  ]), '没有匹配的管理员。试试姓名、手机号或邮箱。') +
    listFooter(visible.length, '位管理员');
}

function adminsPage() {
  return `${head('团队成员', '维护维修人员账号和角色。', action('admin', '新增管理员', '', 'primary'))}
    <section class="panel" aria-label="管理员列表"><div class="toolbar">${search('搜索姓名、手机号或邮箱')}</div><div id="results">${adminRows()}</div></section>`;
}

function locationsPage() {
  const selected = byId(buildings, buildingId);
  const roomList = rooms.filter(room => room.buildingId === buildingId);
  const roomRows = roomList.map(room => [
    `<strong>${escape(room.name)}</strong>`, `${room.computerTotal} 台`, String(room.available), String(room.unavailable),
    `<div class="actions">${action('qrcodes', '二维码', room.id)}${action('room', '编辑', room.id)}${action('delete-room', '删除', room.id, 'danger')}</div>`
  ]);
  return `${head('楼栋与机房', '按楼栋维护机房名称和电脑数量。')}
    <div class="locations">
      <section class="panel"><header class="toolbar"><h2>楼栋</h2>${action('building', '新增楼栋')}</header>
        ${buildings.map(building => `<div class="building">
          <button class="pick" type="button" data-action="pick-building" data-id="${building.id}" aria-pressed="${building.id === buildingId}">${escape(building.name)}<small>${rooms.filter(room => room.buildingId === building.id).length} 间机房</small></button>
          ${action('building', '编辑', building.id)}${action('delete-building', '删除', building.id, 'danger')}
        </div>`).join('') || '<p class="empty">新增楼栋后即可添加机房。</p>'}
      </section>
      <section class="panel"><header class="toolbar"><h2>${selected ? escape(selected.name) + ' / 机房' : '机房'}</h2>${selected ? action('room', '新增机房', '', 'primary') : ''}</header>
        ${table(['机房', '电脑数量', '可用', '报修中', '操作'], roomRows, selected ? '该楼栋暂无机房。' : '请先新增楼栋。')}
      </section>
    </div>`;
}

function openDialog(title, body, buttons, onSubmit) {
  if (attachmentUrl) URL.revokeObjectURL(attachmentUrl);
  attachmentUrl = null;
  dialog.innerHTML = `<form id="dialog-form"><header class="dialog-head"><h2 id="dialog-title">${title}</h2>${action('close', '关闭')}</header>
    <div class="dialog-body">${body}<p class="error" role="alert" hidden></p><p class="muted dialog-progress" role="status" hidden>正在处理…</p></div>
    <footer class="dialog-actions">${buttons}</footer></form>`;
  const form = dialog.querySelector('form');
  form.addEventListener('invalid', () => {
    dialogError('未保存。请检查标出的字段，再试一次。');
  }, true);
  form.addEventListener('input', () => {
    form.querySelector('.error').hidden = true;
  });
  form.addEventListener('submit', event => {
    event.preventDefault();
    if (onSubmit) runDialog(() => onSubmit(new FormData(form)));
  });
  if (!dialog.open) dialog.showModal();
}

function dialogError(message) {
  const error = dialog.querySelector('.error');
  error.hidden = false;
  error.textContent = message;
}

function done(message) {
  dialog.close();
  flash(message);
  loadPage();
}

async function runDialog(operation) {
  const form = dialog.querySelector('form');
  if (!form || form.getAttribute('aria-busy') === 'true') return;
  const buttons = [...form.querySelectorAll('button:not(:disabled)')];
  form.setAttribute('aria-busy', 'true');
  form.querySelector('.dialog-progress').hidden = false;
  buttons.forEach(button => { button.disabled = true; });
  try {
    await operation();
  } catch (error) {
    if (session && dialog.open && dialog.contains(form)) dialogError(error.message);
  } finally {
    form.removeAttribute('aria-busy');
    form.querySelector('.dialog-progress').hidden = true;
    buttons.forEach(button => { button.disabled = false; });
  }
}

const submit = label => `<button class="primary" type="submit">${label}</button>`;
const cancel = action('close', '取消');
function field(label, name, value = '', attributes = '') {
  return `<label>${label}<input name="${name}" value="${escape(value)}" ${attributes}></label>`;
}

function canManageOrder(order) {
  return order.ownerId === null ? session.role === 'SUPER_ADMIN' : order.ownerId === String(session.adminId);
}

function showOrder(order) {
  activeOrder = order;
  const details = [
    ['设备位置', orderLocation(order)], ['故障描述', order.problem],
    ['手机号', order.phone], ['邮箱', order.email], ['报修时间', order.time],
    ['接单人', order.owner ?? '待分配'], ['完工时间', order.completed || '—'], ['维修记录', order.remark || '暂无']
  ];
  const transition = order.status === '待接单' ? action('accept', '接单', order.id, 'primary') :
    order.status === '处理中' && order.ownerId === String(session.adminId) ? action('complete', '登记完工', order.id, 'primary') : '';
  const canDelete = canManageOrder(order);
  const edit = canDelete && order.status !== '已完成' ? action('edit-order', '编辑', order.id) : '';
  const footer = edit + (canDelete ? action('delete-order', '删除', order.id, 'danger') : '') + transition;
  openDialog(`工单 #${order.id}`, `${pill(order.status)}<dl>${details.map(([key, value]) =>
    `<dt>${key}</dt><dd>${escape(value)}</dd>`).join('')}</dl>${order.attachment ?
      action('attachment', '查看故障照片', order.id) + '<div id="order-photo"></div>' : ''}`, footer);
  dialog.querySelector('form').setAttribute('data-order-detail', '');
}

function editAdmin(id) {
  const entry = byId(admins, id);
  const immutable = id === String(session.adminId);
  openDialog(entry ? '编辑管理员' : '新增管理员',
    field('姓名', 'name', entry?.name, 'required maxlength="50"') +
    field('手机号', 'phone', entry?.phone, 'required type="tel" inputmode="numeric" pattern="[0-9]{11}" title="请输入 11 位手机号"') +
    field('邮箱', 'email', entry?.email, 'required type="email" maxlength="255"') +
    (immutable ? `<p>角色 ${pill(roleLabels[entry.role])}</p>` : `<label>角色<select name="role">${['ADMIN', 'SUPER_ADMIN'].map(role =>
      `<option value="${role}" ${entry?.role === role ? 'selected' : ''}>${roleLabels[role]}</option>`).join('')}</select></label>`) +
    field(entry ? '新密码（可选）' : '初始密码', 'password', '', `${entry ? '' : 'required'} type="password" minlength="8" maxlength="72" autocomplete="new-password"`),
    cancel + submit('保存管理员'), async data => {
      const name = data.get('name').trim();
      const phone = data.get('phone');
      if (!name) return dialogError('未保存。请输入姓名。');
      if (admins.some(admin => admin.id !== id && admin.phone === phone)) return dialogError('未保存。该手机号已用于其他账号，请换一个手机号。');
      const password = data.get('password');
      const value = { name, phone, email: data.get('email').trim(), role: immutable ? entry.role : data.get('role'), password: password || undefined };
      await authorized(entry ? `/admins/${id}` : '/admins', { method: entry ? 'PUT' : 'POST', body: value });
      if (!matches(name, phone, value.email, roleLabels[value.role])) query = '';
      done(`管理员「${name}」已${entry ? '更新' : '添加'}`);
    });
}

function editLocation(kind, id) {
  const isRoom = kind === 'room';
  const label = isRoom ? '机房' : '楼栋';
  const entries = isRoom ? rooms : buildings;
  const entry = byId(entries, id);
  openDialog(`${entry ? '编辑' : '新增'}${label}`, field(`${label}名称`, 'name', entry?.name, 'required maxlength="50"') +
    (isRoom ? `<label>所属楼栋<select name="buildingId">${buildings.map(item => `<option value="${item.id}" ${item.id === (entry?.buildingId ?? buildingId) ? 'selected' : ''}>${escape(item.name)}</option>`).join('')}</select></label>` +
      field('电脑数量', 'total', entry?.computerTotal, 'required type="number" min="1" max="2147483647" step="1"') : ''),
    cancel + submit(`保存${label}`), async data => {
      const name = data.get('name').trim();
      const ownerId = data.get('buildingId');
      if (!name) return dialogError(`未保存。请输入${label}名称。`);
      if (entries.some(item => item.id !== id && item.name === name && (!isRoom || item.buildingId === ownerId))) {
        return dialogError(`未保存。该${label}名称已存在，请换一个名称。`);
      }
      const value = isRoom ? { name, buildingId: Number(ownerId), computerTotal: Number(data.get('total')) } : { name };
      const path = isRoom ? '/rooms' : '/buildings';
      const saved = await authorized(entry ? `${path}/${id}` : path, { method: entry ? 'PUT' : 'POST', body: value });
      buildingId = isRoom ? ownerId : String(saved.buildingId);
      done(`${label}「${name}」已${entry ? '更新' : '添加'}`);
    });
}

function confirmDelete(kind, id) {
  const options = {
    admin: [admins, '管理员'], building: [buildings, '楼栋'], room: [rooms, '机房']
  };
  const [entries, label] = options[kind];
  const entry = byId(entries, id);
  if (!entry || (kind === 'admin' && id === String(session.adminId))) return;
  const reason = kind === 'building' && rooms.some(room => room.buildingId === id) ? '请先移除该楼栋下的机房。' : '';
  if (reason) {
    openDialog(`无法删除${label}`, `<p>${reason}</p>`, action('close', '知道了'));
    return;
  }
  openDialog(`删除${label}`, `<p>确定删除「${escape(entry.name)}」吗？</p>`, cancel + submit('确认删除'), async () => {
    await authorized(`/${kind}s/${id}`, { method: 'DELETE' });
    done(`${label}「${entry.name}」已删除`);
  });
}

function downloadFile(blob, name) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 30000);
}

const handlers = {
  history: () => { location.hash = 'orders/completed'; },
  seat(id) {
    selectSeat(Number(id));
    render();
  },
  'seat-page'(id) {
    selectSeat(seatStart(Number(id)));
    render();
    app.querySelector('.seat')?.focus({ preventScroll: true });
  },
  'locate-order'(id) {
    const order = byId(orders, id);
    if (!order) return;
    selectSeat(order.computerNumber);
    render();
    app.querySelector('.seat[aria-pressed="true"]')?.scrollIntoView({ block: 'nearest' });
  },
  'queue-filter'(id, button) {
    queueFilter = button.dataset.value;
    render();
  },
  async logout(id, button) {
    button.disabled = true;
    try {
      await authorized('/auth/logout', { method: 'POST' });
      setSession(null);
    } catch (error) {
      if (session) {
        listError = '退出登录失败。' + error.message;
        render();
      }
    }
  },
  retry: loadPage,
  'open-new-orders'() {
    if (showsOrders()) loadPage();
    else location.hash = 'orders';
  },
  'list-page': id => {
    pageNumber = Number(id);
    document.querySelector('#results').innerHTML = currentPage === 'orders' ? orderRows() : adminRows();
    document.querySelector('#results .table-wrap')?.focus();
  },
  filter(id, button) {
    filter = button.dataset.value;
    pageNumber = 1;
    render();
    [...app.querySelectorAll('[data-action="filter"]')].find(option => option.dataset.value === filter)?.focus();
  },
  order(id) {
    openDialog(`工单 #${id}`, '', '');
    const form = dialog.querySelector('form');
    runDialog(async () => {
      const order = toOrder(await authorized(`/orders/${id}`));
      if (dialog.open && form.isConnected) showOrder(order);
    });
  },
  accept: id => runDialog(async () => {
    await authorized(`/orders/${id}/accept`, { method: 'POST' });
    done(`已接单。工单 #${id} 进入处理中。`);
  }),
  complete(id) {
    openDialog(`登记完工 #${id}`, '<label>维修记录<textarea name="remark" rows="4" maxlength="2000" placeholder="填写处理方法或更换的部件"></textarea></label>',
      cancel + submit('确认完工'), async data => {
        await authorized(`/orders/${id}/complete`, { method: 'POST', body: { remark: data.get('remark').trim() } });
        done(`工单 #${id} 已登记完工。`);
      });
  },
  'edit-order'(id) {
    const detail = activeOrder;
    openDialog(`编辑工单 #${id}`,
      `<label>故障描述<textarea name="problem" rows="4" required maxlength="2000">${escape(detail.problem)}</textarea></label>`,
      cancel + submit('保存工单'), async data => {
        const problem = data.get('problem').trim();
        if (!problem) return dialogError('请输入故障描述。');
        await authorized(`/orders/${id}`, { method: 'PUT', body: { problem } });
        done(`工单 #${id} 已更新。`);
      });
  },
  'delete-order'(id) {
    openDialog(`删除工单 #${id}`, '<p>确定删除这张工单吗？</p>', cancel + submit('确认删除'), async () => {
      await authorized(`/orders/${id}`, { method: 'DELETE' });
      done(`工单 #${id} 已删除。`);
    });
  },
  attachment: id => runDialog(async () => {
    const target = dialog.querySelector('#order-photo');
    const { attachment } = activeOrder;
    const blob = await authorized(`/attachments/${encodeURIComponent(attachment)}`, { as: 'blob' });
    if (!dialog.open || !target.isConnected) return;
    if (attachmentUrl) URL.revokeObjectURL(attachmentUrl);
    attachmentUrl = URL.createObjectURL(blob);
    const image = document.createElement('img');
    image.alt = '故障照片';
    image.src = attachmentUrl;
    target.replaceChildren(image);
  }),
  qrcodes(id) {
    const room = byId(rooms, id);
    const attributes = `required type="number" min="1" max="${room.computerTotal}" step="1"`;
    openDialog(`下载「${escape(room.name)}」设备二维码`, field('起始编号', 'start', 1, attributes) +
      field('结束编号', 'end', Math.min(room.computerTotal, 500), attributes), cancel + submit('下载 ZIP'), async data => {
      const start = Number(data.get('start'));
      const end = Number(data.get('end'));
      if (end < start || end - start >= 500) return dialogError('结束编号应大于或等于起始编号，每次最多下载 500 张。');
      const { blob, filename } = await authorized(`/rooms/${id}/qrcodes`, {
        query: { start, end, mobileReportUrl: new URL('/report/', window.location.origin).href }, as: 'download'
      });
      downloadFile(blob, filename || `repair-${room.name}-${start}-${end}.zip`);
      dialog.close();
      flash('已生成二维码 ZIP。');
    });
  },
  admin: editAdmin,
  building: id => editLocation('building', id),
  room: id => editLocation('room', id),
  'delete-admin': id => confirmDelete('admin', id),
  'delete-building': id => confirmDelete('building', id),
  'delete-room': id => confirmDelete('room', id),
  'pick-building': id => {
    buildingId = id;
    render();
    app.querySelector(`[data-action="pick-building"][data-id="${id}"]`)?.focus();
  },
  close: () => dialog.close()
};

document.addEventListener('click', event => {
  app.querySelectorAll('.masthead details[open]').forEach(menu => {
    if (!menu.contains(event.target) || event.target.closest('a')) menu.open = false;
  });
  const button = event.target.closest('button[data-action]');
  if (button) handlers[button.dataset.action]?.(button.dataset.id, button);
});
app.addEventListener('keydown', event => {
  if (event.key !== 'Escape') return;
  const menu = event.target.closest('.masthead details[open]');
  if (menu) {
    menu.open = false;
    menu.querySelector('summary').focus();
  }
});
app.addEventListener('change', event => {
  if (event.target.id !== 'workbench-room') return;
  workbenchRoomId = event.target.value;
  queueFilter = '全部';
  selectSeat(orders.find(order => order.roomId === workbenchRoomId)?.computerNumber ?? 1);
  render();
});
dialog.addEventListener('close', () => {
  if (dialog.open) return;
  activeOrder = null;
  if (attachmentUrl) URL.revokeObjectURL(attachmentUrl);
  attachmentUrl = null;
});
dialog.addEventListener('cancel', event => {
  if (dialog.querySelector('[aria-busy="true"]')) event.preventDefault();
});
document.querySelector('.notice-dismiss').addEventListener('click', clearNotice);
app.addEventListener('invalid', event => {
  if (event.target.form?.id !== 'login-form') return;
  const error = document.querySelector('#login-error');
  error.hidden = false;
  error.textContent = '未登录。请填写手机号和密码。';
}, true);
app.addEventListener('input', event => {
  if (event.target.form?.id === 'login-form') document.querySelector('#login-error').hidden = true;
  if (event.target.id !== 'search') return;
  query = event.target.value;
  pageNumber = 1;
  document.querySelector('#results').innerHTML = currentPage === 'orders' ? orderRows() : adminRows();
});
app.addEventListener('submit', async event => {
  if (event.target.id !== 'login-form') return;
  event.preventDefault();
  const form = event.target;
  const button = form.querySelector('[type=submit]');
  if (button.disabled) return;
  const data = new FormData(form);
  const error = form.querySelector('#login-error');
  error.hidden = true;
  button.disabled = true;
  button.textContent = '正在登录…';
  try {
    setSession(await login({ phone: data.get('phone').trim(), password: data.get('password') }));
  } catch (failure) {
    error.hidden = false;
    error.textContent = failure.status === 401 ? '手机号或密码不匹配，请重试。' : failure.message;
  } finally {
    button.disabled = false;
    button.textContent = '登录';
  }
});
window.addEventListener('hashchange', route);
setSession(session);
