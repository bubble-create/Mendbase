export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

const messages = {
  400: '请检查输入内容。',
  401: '请重新登录。',
  403: '当前账号没有权限执行此操作。',
  404: '找不到这条记录，可能已被移除。',
  409: '记录已变化或存在冲突，请核对后重试。',
  413: '文件太大，请选择 5 MB 以内的照片。',
  429: '操作过于频繁，请稍后再试。'
};

export async function request(path, { method = 'GET', token, body, query, signal, as = 'json' } = {}) {
  const url = new URL('/api' + path, window.location.origin);
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value != null && value !== '') url.searchParams.set(key, value);
  }
  const headers = new Headers({ Accept: as === 'json' ? 'application/json, application/problem+json' : '*/*' });
  if (token) headers.set('Authorization', 'Bearer ' + token);
  if (body !== undefined && !(body instanceof FormData)) {
    headers.set('Content-Type', 'application/json');
    body = JSON.stringify(body);
  }
  let response;
  try {
    response = await fetch(url, { method, headers, body, signal, cache: 'no-store' });
  } catch (error) {
    if (signal?.aborted) throw error;
    throw new ApiError(0, '无法连接报修服务，请检查网络后重试。');
  }
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}));
    const detail = typeof problem?.detail === 'string' && /[\u3400-\u9fff]/.test(problem.detail) ? problem.detail : '';
    throw new ApiError(response.status, detail || messages[response.status] || '服务暂时不可用，请稍后重试。');
  }
  if (response.status === 204) return;
  if (as === 'download') {
    const encodedName = response.headers.get('Content-Disposition')?.match(/filename\*=UTF-8''([^;]+)/i)?.[1];
    return { blob: await response.blob(), filename: encodedName ? decodeURIComponent(encodedName) : undefined };
  }
  if (as === 'blob') return response.blob();
  try {
    return await response.json();
  } catch {
    throw new ApiError(0, '服务器返回了无法识别的数据，请检查 API 转发配置。');
  }
}

export async function listAll(fetchPage, query = {}, signal) {
  const items = [];
  const size = 100;
  for (let page = 1; ; page++) {
    const response = await fetchPage({ ...query, page, size }, signal);
    items.push(...response.items);
    if (!response.items.length || page * size >= response.total) return items;
  }
}
