const $ = (id) => document.getElementById(id);
let activeId = null;
let portfolios = [];
let stocklists = [];
let activeStocklistId = null;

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
  activeStocklistId = null;
  $('portfolio-view').hidden = true;
  $('stock-view').hidden = true;
  $('stocklist-view').hidden = true;
  $('friends-view').hidden = true;
  $('analysis-view').hidden = true;
  $('registration-view').hidden = true;
  $('login-view').hidden = false;
}
function showSignedIn() {
  $('login-view').hidden = true;
  $('registration-view').hidden = true;
  $('portfolio-view').hidden = false;
  $('stock-view').hidden = true;
  $('stocklist-view').hidden = true;
  $('friends-view').hidden = true;
  $('analysis-view').hidden = true;
}
function showView(id) {
  for (const view of ['portfolio-view', 'stock-view', 'stocklist-view', 'friends-view', 'analysis-view']) {
    $(view).hidden = view !== id;
  }
  message();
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
  $('portfolio-statistics').hidden = true;
  $('show-portfolio-statistics').hidden = true;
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
  $('portfolio-statistics').hidden = true;
  $('show-portfolio-statistics').hidden = details.holdings.length === 0;
  $('show-portfolio-statistics').textContent = 'Show statistics';
  $('portfolio-detail').hidden = false;
}
function renderStatisticsMatrix(name, symbols, values, format) {
  const head = $(`${name}-head`);
  const body = $(`${name}-body`);
  head.replaceChildren();
  body.replaceChildren();
  const headings = document.createElement('tr');
  for (const label of ['Stock', ...symbols]) {
    const cell = document.createElement('th');
    cell.textContent = label;
    headings.append(cell);
  }
  head.append(headings);
  symbols.forEach((symbol, index) => {
    const row = document.createElement('tr');
    const label = document.createElement('th');
    label.scope = 'row';
    label.textContent = symbol;
    row.append(label);
    for (const value of values[index]) {
      const cell = document.createElement('td');
      cell.textContent = value == null ? 'n/a' : format(value);
      row.append(cell);
    }
    body.append(row);
  });
}
$('show-portfolio-statistics').addEventListener('click', async event => {
  const id = activeId;
  const button = event.currentTarget;
  if (id == null) return;
  button.disabled = true;
  message();
  try {
    const statistics = await api(`/api/portfolios/${id}/statistics`);
    if (activeId !== id) return;
    const enough = statistics.pricesUsed >= 11;
    $('statistics-summary').textContent = enough
      ? `${statistics.pricesUsed} shared closing dates (${statistics.from} to ${statistics.to}). Beta compares each stock with the equal-weight portfolio basket.`
      : 'Not enough shared price data. At least 11 common closing dates are needed.';
    const rows = $('stock-statistics');
    rows.replaceChildren();
    for (const stock of statistics.stocks) {
      const row = document.createElement('tr');
      for (const value of [stock.symbol, stock.priceCv == null ? 'n/a' : `${(stock.priceCv * 100).toFixed(2)}%`,
        stock.beta == null ? 'n/a' : stock.beta.toFixed(2)]) {
        const cell = document.createElement('td');
        cell.textContent = value;
        row.append(cell);
      }
      rows.append(row);
    }
    renderStatisticsMatrix('covariance', statistics.symbols, statistics.covariance,
      value => (value * 10000).toFixed(4));
    $('portfolio-statistics').hidden = false;
    button.textContent = 'Refresh statistics';
  } catch (error) { handleError(error); }
  finally { button.disabled = false; }
});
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
$('open-registration').addEventListener('click', () => {
  $('login-view').hidden = true;
  $('registration-view').hidden = false;
  message();
  $('registration-username').focus();
});
$('back-to-login').addEventListener('click', () => {
  $('registration-view').hidden = true;
  $('login-view').hidden = false;
  message();
});
$('registration-form').addEventListener('submit', async event => {
  event.preventDefault();
  const button = event.submitter;
  button.disabled = true;
  message();
  const username = $('registration-username').value.trim();
  try {
    const result = await api('/api/accounts', {method: 'POST', body: JSON.stringify({
      username, email: $('registration-email').value.trim(),
      password: $('registration-password').value.trim()
    })});
    event.currentTarget.reset();
    $('username').value = username;
    $('registration-view').hidden = true;
    $('login-view').hidden = false;
    message(result.message);
    $('password').focus();
  } catch (error) { handleError(error); }
  finally { button.disabled = false; }
});
async function logOut() {
  try { await api('/api/session', {method: 'DELETE'}); showSignedOut(); message('Signed out.'); }
  catch (error) { handleError(error); }
}
$('logout').addEventListener('click', logOut);
$('logout-stocks').addEventListener('click', logOut);
$('logout-stocklists').addEventListener('click', logOut);
$('logout-friends').addEventListener('click', logOut);
$('logout-analysis').addEventListener('click', logOut);
for (const id of ['open-stocks', 'stocklists-to-stocks', 'friends-to-stocks', 'analysis-to-stocks']) {
  $(id).addEventListener('click', () => showView('stock-view'));
}
for (const id of ['open-portfolios', 'stocklists-to-portfolios', 'friends-to-portfolios', 'analysis-to-portfolios']) {
  $(id).addEventListener('click', () => showView('portfolio-view'));
}
for (const id of ['open-stocklists', 'open-stocklists-from-stocks', 'friends-to-stocklists', 'analysis-to-stocklists']) {
  $(id).addEventListener('click', () => {
    showView('stocklist-view');
    loadStocklists().catch(handleError);
  });
}
for (const id of ['open-friends', 'open-friends-from-stocks', 'stocklists-to-friends', 'analysis-to-friends']) {
  $(id).addEventListener('click', () => {
    showView('friends-view');
    loadFriends().catch(handleError);
  });
}
for (const id of ['open-analysis', 'open-analysis-from-stocks', 'stocklists-to-analysis', 'friends-to-analysis']) {
  $(id).addEventListener('click', () => showView('analysis-view'));
}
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

async function loadQuote(symbol) {
  const quote = await api(`/api/stocks/${encodeURIComponent(symbol)}`);
  $('quote-name').textContent = quote.symbol;
  $('quote-time').textContent = quote.timestamp.replace('T', ' ');
  for (const field of ['open', 'high', 'low', 'close']) {
    $(`quote-${field}`).textContent = money(quote[field]);
  }
  $('quote-volume').textContent = new Intl.NumberFormat('en-CA').format(quote.volume);
  $('quote-details').hidden = false;
}
$('quote-form').addEventListener('submit', async event => {
  event.preventDefault();
  const button = event.submitter;
  button.disabled = true;
  $('quote-details').hidden = true;
  message();
  try { await loadQuote($('quote-symbol').value.trim()); }
  catch (error) { handleError(error); }
  finally { button.disabled = false; }
});
$('daily-form').addEventListener('submit', async event => {
  event.preventDefault();
  const button = event.submitter;
  button.disabled = true;
  message();
  const symbol = $('daily-symbol').value.trim();
  const data = {
    symbol, date: $('daily-date').value,
    open: Number($('daily-open').value), high: Number($('daily-high').value),
    low: Number($('daily-low').value), close: Number($('daily-close').value),
    volume: Number($('daily-volume').value)
  };
  try {
    const result = await api('/api/stocks/daily', {method: 'POST', body: JSON.stringify(data)});
    $('daily-form').reset();
    $('quote-symbol').value = symbol;
    await loadQuote(symbol);
    message(result.message);
  } catch (error) { handleError(error); }
  finally { button.disabled = false; }
});

async function loadStocklists(preferredId = activeStocklistId) {
  stocklists = await api('/api/stocklists');
  const list = $('stocklist-list');
  list.replaceChildren();
  if (!stocklists.length) {
    list.textContent = 'No stocklists available. Create one below.';
    activeStocklistId = null;
    $('stocklist-detail-title').textContent = 'Choose one from the list';
    $('stocklist-id').textContent = '';
    $('stocklist-detail').hidden = true;
    return;
  }
  const selected = stocklists.some(item => item.id === preferredId) ? preferredId : stocklists[0].id;
  for (const item of stocklists) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'portfolio-item stocklist-item';
    button.dataset.id = item.id;
    const name = document.createElement('span');
    name.textContent = item.name;
    const description = document.createElement('small');
    description.textContent = `${item.owned ? 'Yours' : `By ${item.owner}`} · ${item.visibility}`;
    button.append(name, description);
    button.addEventListener('click', () => loadStocklistDetails(item.id).catch(handleError));
    list.append(button);
  }
  await loadStocklistDetails(selected);
}
async function loadStocklistDetails(id) {
  const details = await api(`/api/stocklists/${id}`);
  const summary = stocklists.find(item => item.id === id);
  activeStocklistId = id;
  for (const button of $('stocklist-list').querySelectorAll('button')) {
    const selected = Number(button.dataset.id) === id;
    button.classList.toggle('active', selected);
    button.setAttribute('aria-pressed', String(selected));
  }
  $('stocklist-detail-title').textContent = details.name;
  $('stocklist-id').textContent = `Stocklist ID: #${id}`;
  $('stocklist-meta').textContent = `${summary.owned ? 'Yours' : `By ${summary.owner}`} · ${summary.visibility}`;
  $('stocklist-total').textContent = money(details.total);
  const rows = $('stocklist-holdings');
  const remove = $('stocklist-remove-symbol');
  rows.replaceChildren();
  remove.replaceChildren();
  for (const holding of details.holdings) {
    const row = document.createElement('tr');
    for (const value of [holding.symbol, holding.shares, money(holding.lastClose), money(holding.marketValue)]) {
      const cell = document.createElement('td');
      cell.textContent = value;
      row.append(cell);
    }
    rows.append(row);
    const option = document.createElement('option');
    option.value = holding.symbol;
    option.textContent = holding.symbol;
    remove.append(option);
  }
  $('stocklist-empty').hidden = details.holdings.length > 0;
  $('stocklist-owner-actions').hidden = !summary.owned;
  $('stocklist-remove-form').hidden = !summary.owned || details.holdings.length === 0;
  $('stocklist-visibility').textContent = summary.visibility === 'public' ? 'Make private' : 'Make public';
  $('stocklist-detail').hidden = false;
  await loadReviews(id, summary);
}
async function loadReviews(id, summary) {
  const reviews = await api(`/api/stocklists/${id}/reviews`);
  const list = $('reviews-list');
  list.replaceChildren();
  if (!reviews.length) list.textContent = 'No reviews yet.';
  for (const review of reviews) {
    const item = document.createElement('div');
    item.className = 'review-item';
    const meta = document.createElement('div');
    meta.className = 'review-meta';
    const author = document.createElement('strong');
    author.textContent = review.username;
    const date = document.createElement('span');
    date.textContent = `Posted ${review.createdAt.replace('T', ' ')}` +
        (review.modifiedAt === review.createdAt ? '' : ` · Edited ${review.modifiedAt.replace('T', ' ')}`);
    meta.append(author, date);
    const content = document.createElement('p');
    content.textContent = review.content;
    item.append(meta, content);
    if (summary.owned && !review.mine) {
      const remove = document.createElement('button');
      remove.type = 'button';
      remove.textContent = 'Remove review';
      remove.addEventListener('click', async () => {
        if (!window.confirm(`Remove ${review.username}'s review?`)) return;
        remove.disabled = true;
        message();
        try {
          const result = await api(`/api/stocklists/${id}/reviews`, {method: 'DELETE',
            body: JSON.stringify({userId: review.userId, email: review.email})});
          await loadReviews(id, summary);
          message(result.message);
        } catch (error) { handleError(error); }
        finally { remove.disabled = false; }
      });
      item.append(remove);
    }
    list.append(item);
  }
  const mine = reviews.find(review => review.mine);
  $('review-content').value = mine ? mine.content : '';
  $('review-delete-mine').hidden = !mine;
}
async function stocklistAction(form, path, method, payload, preferredId = activeStocklistId) {
  const buttons = [...form.querySelectorAll('button')];
  buttons.forEach(button => { button.disabled = true; });
  message();
  try {
    const result = await api(path, {method, ...(payload === undefined ? {} : {body: JSON.stringify(payload)})});
    if (form.tagName === 'FORM') form.reset();
    await loadStocklists(typeof preferredId === 'function' ? preferredId(result) : preferredId);
    message(result.message);
  } catch (error) { handleError(error); }
  finally { buttons.forEach(button => { button.disabled = false; }); }
}
$('refresh-stocklists').addEventListener('click', () => { message(); loadStocklists().catch(handleError); });
$('stocklist-create-form').addEventListener('submit', event => {
  event.preventDefault();
  stocklistAction(event.currentTarget, '/api/stocklists', 'POST', {name: $('stocklist-create-name').value.trim()}, result => result.id);
});
$('stocklist-add-form').addEventListener('submit', event => {
  event.preventDefault();
  stocklistAction(event.currentTarget, `/api/stocklists/${activeStocklistId}/stocks`, 'POST',
      {symbol: $('stocklist-add-symbol').value.trim(), shares: Number($('stocklist-add-shares').value)});
});
$('stocklist-remove-form').addEventListener('submit', event => {
  event.preventDefault();
  const symbol = $('stocklist-remove-symbol').value;
  stocklistAction(event.currentTarget, `/api/stocklists/${activeStocklistId}/stocks/${encodeURIComponent(symbol)}`, 'DELETE');
});
$('stocklist-visibility').addEventListener('click', () => {
  const summary = stocklists.find(item => item.id === activeStocklistId);
  stocklistAction($('stocklist-visibility').parentElement, `/api/stocklists/${activeStocklistId}/visibility`,
      'PUT', {publicList: summary.visibility !== 'public'});
});
$('stocklist-share-form').addEventListener('submit', event => {
  event.preventDefault();
  const method = event.submitter.value === 'share' ? 'POST' : 'DELETE';
  stocklistAction(event.currentTarget, `/api/stocklists/${activeStocklistId}/share`, method,
      {username: $('stocklist-friend').value.trim()});
});
$('stocklist-delete').addEventListener('click', () => {
  if (!window.confirm(`Delete stocklist #${activeStocklistId}? This also deletes its reviews and shares.`)) return;
  stocklistAction($('stocklist-delete').parentElement, `/api/stocklists/${activeStocklistId}`, 'DELETE', undefined, null);
});
$('review-form').addEventListener('submit', async event => {
  event.preventDefault();
  const button = event.submitter;
  const id = activeStocklistId;
  button.disabled = true;
  message();
  try {
    const result = await api(`/api/stocklists/${id}/reviews/mine`, {method: 'PUT',
      body: JSON.stringify({content: $('review-content').value})});
    await loadReviews(id, stocklists.find(item => item.id === id));
    message(result.message);
  } catch (error) { handleError(error); }
  finally { button.disabled = false; }
});
$('review-delete-mine').addEventListener('click', async event => {
  if (!window.confirm('Delete your review?')) return;
  const button = event.currentTarget;
  const id = activeStocklistId;
  button.disabled = true;
  message();
  try {
    const result = await api(`/api/stocklists/${id}/reviews/mine`, {method: 'DELETE'});
    await loadReviews(id, stocklists.find(item => item.id === id));
    message(result.message);
  } catch (error) { handleError(error); }
  finally { button.disabled = false; }
});
$('review-remove-by-id-form').addEventListener('submit', async event => {
  event.preventDefault();
  const id = Number($('review-remove-id').value);
  if (!window.confirm(`Delete your review on stocklist #${id}?`)) return;
  const button = event.submitter;
  button.disabled = true;
  message();
  try {
    const result = await api(`/api/stocklists/${id}/reviews/mine`, {method: 'DELETE'});
    event.currentTarget.reset();
    if (id === activeStocklistId) await loadReviews(id, stocklists.find(item => item.id === id));
    message(result.message);
  } catch (error) { handleError(error); }
  finally { button.disabled = false; }
});

async function loadFriends() {
  const [requests, friends] = await Promise.all([
    api('/api/friends/requests'), api('/api/friends')
  ]);
  const received = $('received-requests');
  received.replaceChildren();
  if (!requests.length) received.textContent = 'No pending requests.';
  for (const request of requests) {
    const item = document.createElement('div');
    item.className = 'friend-entry';
    const name = document.createElement('strong');
    name.textContent = request.username;
    const email = document.createElement('span');
    email.textContent = request.requesterEmail;
    item.append(name, email);
    if (request.sentAt) {
      const date = document.createElement('span');
      date.textContent = `Sent ${request.sentAt.replace('T', ' ')}`;
      item.append(date);
    }
    const actions = document.createElement('div');
    actions.className = 'request-actions';
    for (const [label, accept] of [['Accept', true], ['Decline', false]]) {
      const button = document.createElement('button');
      button.type = 'button';
      button.textContent = label;
      button.addEventListener('click', async () => {
        for (const choice of actions.querySelectorAll('button')) choice.disabled = true;
        message();
        try {
          const result = await api('/api/friends/requests/respond', {method: 'POST',
            body: JSON.stringify({requesterId: request.requesterId,
              requesterEmail: request.requesterEmail, accept})});
          await loadFriends();
          message(result.message);
        } catch (error) {
          await loadFriends().catch(() => {});
          handleError(error);
        }
      });
      actions.append(button);
    }
    item.append(actions);
    received.append(item);
  }
  const current = $('friends-list');
  current.replaceChildren();
  if (!friends.length) current.textContent = 'No friends yet.';
  for (const friend of friends) {
    const item = document.createElement('div');
    item.className = 'friend-entry';
    const name = document.createElement('strong');
    name.textContent = friend.username;
    const email = document.createElement('span');
    email.textContent = friend.email;
    item.append(name, email);
    current.append(item);
  }
}
$('refresh-friends').addEventListener('click', () => { message(); loadFriends().catch(handleError); });
$('friend-request-form').addEventListener('submit', async event => {
  event.preventDefault();
  const button = event.submitter;
  button.disabled = true;
  message();
  try {
    const result = await api('/api/friends/requests', {method: 'POST',
      body: JSON.stringify({username: $('friend-username').value.trim(), email: $('friend-email').value.trim()})});
    event.currentTarget.reset();
    await loadFriends();
    message(result.message);
  } catch (error) { handleError(error); }
  finally { button.disabled = false; }
});

$('analysis-form').addEventListener('submit', async event => {
  event.preventDefault();
  const buttons = [...event.currentTarget.querySelectorAll('button')];
  buttons.forEach(button => { button.disabled = true; });
  message();
  const simulation = event.submitter.value === 'simulation';
  try {
    const result = await api(`/api/analysis/${simulation ? 'simulation' : 'history'}`, {
      method: 'POST', body: JSON.stringify({symbol: $('analysis-symbol').value.trim(),
        interval: $('analysis-interval').value})
    });
    $('analysis-context').textContent = `${simulation ? 'Simulated' : 'Historical'} prices: ${result.symbol}`;
    $('analysis-range').textContent = `${result.from.replace('T', ' ')} to ${result.to.replace('T', ' ')}`;
    $('analysis-note').hidden = !simulation;
    const rows = $('analysis-rows');
    rows.replaceChildren();
    for (const price of result.prices) {
      const row = document.createElement('tr');
      for (const value of [simulation ? price.date : price.timestamp,
        price.close == null ? 'n/a' : Number(price.close).toFixed(2)]) {
        const cell = document.createElement('td');
        cell.textContent = value;
        row.append(cell);
      }
      rows.append(row);
    }
    $('analysis-empty').hidden = result.prices.length > 0;
    $('analysis-empty').textContent = simulation
      ? 'No historical closing prices found for this symbol.'
      : 'No historical closing prices found for this interval.';
    message(`${result.prices.length} ${simulation ? 'simulated' : 'historical'} prices.`);
  } catch (error) { handleError(error); }
  finally { buttons.forEach(button => { button.disabled = false; }); }
});

api('/api/session').then(async session => {
  showSignedIn();
  await loadPortfolios();
}).catch(error => {
  if (error.status === 401) showSignedOut();
  else handleError(error);
});
