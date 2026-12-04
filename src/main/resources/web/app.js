const $ = (id) => document.getElementById(id);
let activeId = null;
let portfolios = [];

const money = (value) => value == null ? '—' : new Intl.NumberFormat('en-CA', {style: 'currency', currency: 'CAD'}).format(value);
function message(text = '', error = false) {
  $('message').textContent = text;
  $('message').classList.toggle('error', error);
}
async function api(path, options = {}) {
  const response = await fetch(path, {headers: {'Content-Type': 'application/json'}, ...options});
  if (response.status === 204) return null;
  const text = await response.text();
  let data;
  try { data = JSON.parse(text); }
  catch { data = {message: text}; }
  if (!response.ok) throw Object.assign(new Error(data.message || data.title || 'The request failed.'), {status: response.status});
  return data;
}
function showSignedOut() {
  activeId = null;
  $('logout').hidden = true;
  $('portfolio-view').hidden = true;
  $('login-view').hidden = false;
}
function showSignedIn() {
  $('logout').hidden = false;
  $('login-view').hidden = true;
  $('portfolio-view').hidden = false;
}
async function loadPortfolios(preferredId = activeId) {
  portfolios = await api('/api/portfolios');
  const list = $('portfolio-list');
  list.replaceChildren();
  if (!portfolios.length) {
    list.textContent = 'No portfolios yet. Create one below.';
    clearDetails();
    return;
  }
  const selected = portfolios.some(p => p.id === preferredId) ? preferredId : portfolios[0].id;
  for (const p of portfolios) {
    const button = document.createElement('button');
    button.className = 'portfolio-item';
    button.type = 'button';
    button.dataset.id = p.id;
    const label = document.createElement('span');
    label.textContent = p.name;
    const amount = document.createElement('span');
    amount.className = 'amount';
    amount.textContent = money(p.cash);
    button.append(label, amount);
    button.addEventListener('click', () => loadDetails(p.id).catch(handleError));
    list.append(button);
  }
  await loadDetails(selected);
}
function clearDetails() {
  activeId = null;
  $('detail-title').textContent = 'Choose one from the list';
  $('portfolio-id').textContent = '';
  $('portfolio-detail').hidden = true;
}
async function loadDetails(id) {
  const details = await api(`/api/portfolios/${id}`);
  activeId = id;
  for (const button of $('portfolio-list').querySelectorAll('button')) {
    button.classList.toggle('active', Number(button.dataset.id) === id);
    button.setAttribute('aria-pressed', String(Number(button.dataset.id) === id));
  }
  $('detail-title').textContent = details.portfolio.name;
  $('portfolio-id').textContent = `Portfolio ID: #${id}`;
  const target = $('transfer-target');
  target.replaceChildren();
  for (const portfolio of portfolios.filter(portfolio => portfolio.id !== id)) {
    const option = document.createElement('option');
    option.value = portfolio.id;
    option.textContent = `${portfolio.name} (#${portfolio.id})`;
    target.append(option);
  }
  $('transfer-form').hidden = target.options.length === 0;
  $('cash').textContent = money(details.portfolio.cash);
  $('stock-total').textContent = money(details.stockTotal);
  $('total').textContent = money(Number(details.portfolio.cash) + Number(details.stockTotal));
  const rows = $('holdings');
  rows.replaceChildren();
  for (const h of details.holdings) {
    const row = document.createElement('tr');
    for (const value of [h.symbol, h.shares, money(h.lastClose), money(h.marketValue)]) {
      const cell = document.createElement('td');
      cell.textContent = value;
      row.append(cell);
    }
    rows.append(row);
  }
  $('empty-holdings').hidden = details.holdings.length > 0;
  $('portfolio-detail').hidden = false;
}
function handleError(error) {
  if (error.status === 401) showSignedOut();
  message(error.message, true);
}

$('login-form').addEventListener('submit', async event => {
  event.preventDefault();
  const button = event.submitter;
  button.disabled = true;
  message();
  try {
    const session = await api('/api/session', {method: 'POST', body: JSON.stringify({username: $('username').value, password: $('password').value})});
    $('password').value = '';
    showSignedIn();
    await loadPortfolios();
  } catch (error) { handleError(error); }
  finally { button.disabled = false; }
});
$('logout').addEventListener('click', async () => {
  try { await api('/api/session', {method: 'DELETE'}); showSignedOut(); message('Signed out.'); }
  catch (error) { handleError(error); }
});
$('refresh').addEventListener('click', () => { message(); loadPortfolios().catch(handleError); });
async function submitAction(event, path, payload, selectedId) {
  event.preventDefault();
  const form = event.currentTarget;
  const buttons = [...form.querySelectorAll('button')];
  buttons.forEach(button => { button.disabled = true; });
  message();
  try {
    const result = await api(path, {method: 'POST', body: JSON.stringify(payload)});
    form.reset();
    await loadPortfolios(typeof selectedId === 'function' ? selectedId(result) : selectedId);
    message(result.message);
  } catch (error) { handleError(error); }
  finally { buttons.forEach(button => { button.disabled = false; }); }
}
$('create-form').addEventListener('submit', event => {
  submitAction(event, '/api/portfolios', {name: $('create-name').value.trim()}, result => result.id);
});
$('cash-form').addEventListener('submit', event => {
  const id = activeId;
  if (id == null) { event.preventDefault(); return; }
  const action = event.submitter.value;
  submitAction(event, `/api/portfolios/${id}/${action}`, {amount: $('cash-amount').value}, id);
});
$('transfer-form').addEventListener('submit', event => {
  const id = activeId;
  if (id == null) { event.preventDefault(); return; }
  submitAction(event, `/api/portfolios/${id}/transfer`, {toId: Number($('transfer-target').value), amount: $('transfer-amount').value}, id);
});
$('trade-form').addEventListener('submit', event => {
  const id = activeId;
  if (id == null) { event.preventDefault(); return; }
  const action = event.submitter.value;
  submitAction(event, `/api/portfolios/${id}/${action}`, {symbol: $('trade-symbol').value.trim(), shares: Number($('trade-shares').value)}, id);
});

api('/api/session').then(async session => {
  showSignedIn();
  await loadPortfolios();
}).catch(error => {
  if (error.status === 401) showSignedOut();
  else handleError(error);
});
