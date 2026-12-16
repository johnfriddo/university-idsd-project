/**
 * The web page: login, navigation, the six screens and their charts (Chart.js, loaded by index.html as a WebJar).
 *
 * The screens talk to the server only through SolarApi (Remote Proxy), never with fetch. What a role may see is read
 * from the session only to hide useless buttons: the server checks every request again with its Reference Monitor.
 */
import { RequestSender, SolarApi } from './api.js';

const api = new SolarApi({ onUnauthorized: () => showLogin('La sessione è scaduta: accedi di nuovo.') });
const $ = id => document.getElementById(id);

// ================================================================ formatting (Italian)

const numberFormats = new Map();

function number(value, decimals = 0) {
    if (value === null || value === undefined || Number.isNaN(value)) {
        return '–';
    }
    if (!numberFormats.has(decimals)) {
        numberFormats.set(decimals, new Intl.NumberFormat('it-IT',
            { minimumFractionDigits: decimals, maximumFractionDigits: decimals }));
    }
    return numberFormats.get(decimals).format(value);
}

const kWh = (wattHours, decimals = 1) => `${number(wattHours / 1000, decimals)} kWh`;
const wh = wattHours => `${number(wattHours)} Wh`;

/** A date of the calendar (2019-06-15 or 2019-06), with no time zone conversion. */
function calendar(isoDate) {
    const [year, month, day] = isoDate.split('-').map(Number);
    return new Date(year, month - 1, day ?? 1);
}

const formats = {
    day: new Intl.DateTimeFormat('it-IT', { day: 'numeric', month: 'short', year: 'numeric' }),
    longDay: new Intl.DateTimeFormat('it-IT', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }),
    month: new Intl.DateTimeFormat('it-IT', { month: 'long', year: 'numeric' }),
    shortMonth: new Intl.DateTimeFormat('it-IT', { month: 'short', year: '2-digit' }),
    instant: new Intl.DateTimeFormat('it-IT', { dateStyle: 'short', timeStyle: 'medium' }),
};
const day = isoDate => formats.day.format(calendar(isoDate));
const longDay = isoDate => formats.longDay.format(calendar(isoDate));
const capitalize = text => text.charAt(0).toUpperCase() + text.slice(1);
const month = yearMonth => capitalize(formats.month.format(calendar(yearMonth)));
const shortMonth = yearMonth => formats.shortMonth.format(calendar(yearMonth));
/** 2017-12 → 2016-12 */
const previousYear = yearMonth => `${Number(yearMonth.slice(0, 4)) - 1}${yearMonth.slice(4)}`;
const instant = isoInstant => isoInstant ? formats.instant.format(new Date(isoInstant)) : '–';
/** 2019-06-15T10:15:00 → 10:15 (the dataset has no time zone: the text is used as it is) */
const time = localDateTime => localDateTime.slice(11, 16);
const pad = value => String(value).padStart(2, '0');
/** 10 → 10:00–11:00 */
const hourRange = hour => `${pad(hour)}:00–${pad((Number(hour) + 1) % 24)}:00`;
/** 2019-06-15T10:00 → 15 giu 2019, 10:00–11:00 */
const hourSlot = label => `${day(label.slice(0, 10))}, ${hourRange(Number(label.slice(11, 13)))}`;
const shortHash = hex => hex && hex.length > 14 ? `${hex.slice(0, 8)}…${hex.slice(-6)}` : (hex ?? '–');

const WEATHER = { 1: 'Sereno', 2: 'Poco nuvoloso', 3: 'Nuvoloso', 4: 'Coperto', 5: 'Precipitazioni' };
const weather = type => WEATHER[type] ?? String(type);
const ROLES = { USER: 'Utente', ANALYST: 'Analista', ADMIN: 'Amministratore' };

function periodName(period) {
    if (period === 'all') {
        return 'Intero dataset';
    }
    return period.length === 4 ? `Anno ${period}` : month(period);
}

const ERRORS = {
    0: 'Il server non risponde: controlla che sia acceso.',
    400: 'Dati non validi.',
    401: 'Accesso non riuscito: nome utente o password errati, oppure sessione scaduta.',
    403: 'Il tuo ruolo non ha il permesso per questa funzione.',
    404: 'Dati non trovati.',
    409: 'Operazione in conflitto con lo stato attuale dei dati.',
    503: 'La blockchain non è raggiungibile in questo momento: riprova più tardi.',
};

/** An Italian explanation of an error, followed by the detail given by the server. */
function errorMessage(error) {
    const text = ERRORS[error?.status] ?? 'Si è verificato un errore.';
    return error?.status && error.message ? `${text} (${error.message})` : text;
}

// ================================================================ building the page

/** Creates an element; props: class, text, on<Event> handlers and any attribute. */
function el(tag, props = {}, ...children) {
    const node = document.createElement(tag);
    for (const [name, value] of Object.entries(props)) {
        if (value === undefined || value === null || value === false) {
            continue;
        }
        if (name === 'class') {
            node.className = value;
        } else if (name === 'text') {
            node.textContent = value;
        } else if (name.startsWith('on') && typeof value === 'function') {
            node.addEventListener(name.slice(2).toLowerCase(), value);
        } else {
            node.setAttribute(name, value === true ? '' : String(value));
        }
    }
    return append(node, children);
}

function append(node, children) {
    for (const child of children.flat(Infinity)) {
        if (child !== undefined && child !== null && child !== false) {
            node.append(child instanceof Node ? child : document.createTextNode(String(child)));
        }
    }
    return node;
}

/** Replaces the content of a node. */
function fill(node, ...children) {
    node.replaceChildren();
    return append(node, children);
}

/** A table; columns: [{ label, value(row), numeric }]. */
function table(columns, rows) {
    return el('div', { class: 'table-wrap' }, el('table', {},
        el('thead', {}, el('tr', {}, columns.map(column =>
            el('th', { scope: 'col', class: column.numeric ? 'num' : null, text: column.label })))),
        el('tbody', {}, rows.map(row => el('tr', {}, columns.map(column =>
            el('td', { class: column.numeric ? 'num' : null }, column.value(row))))))));
}

const loading = (text = 'Caricamento…') => el('p', { class: 'muted loading', role: 'status', text });
const card = (title, ...children) => el('section', { class: 'card' }, el('h3', { text: title }), ...children);
const failure = error => el('p', { class: 'message fail', role: 'alert', text: errorMessage(error) });

/** A big number with its label. */
const tile = (label, value, note) => el('div', { class: 'tile' },
    el('div', { class: 'tile-label', text: label }),
    el('div', { class: 'tile-value', text: value }),
    note ? el('div', { class: 'tile-note', text: note }) : null);

/** A state: the colour never carries the meaning alone, there is always a symbol and a word. */
const badge = (kind, symbol, label) => el('span', { class: `badge badge-${kind}` },
    el('span', { 'aria-hidden': 'true', text: symbol }), ` ${label}`);

// ================================================================ charts

const liveCharts = new Set();

/**
 * A figure with a title, a chart with one series and one axis, and the table of the same values, so no value is
 * reachable only through the chart.
 *
 * spec: { title, note, kind: 'bar'|'line', labels, longLabels, labelHeader, values, unit, format }
 */
function chartFigure(spec) {
    const canvas = el('canvas', { role: 'img', 'aria-label': `${spec.title}: grafico; i valori sono nella tabella` });
    const longLabels = spec.longLabels ?? spec.labels;
    const figure = el('figure', { class: 'chart' },
        el('figcaption', {}, el('span', { class: 'chart-title', text: spec.title }),
            spec.note ? el('span', { class: 'chart-note', text: spec.note }) : null),
        el('div', { class: 'chart-box' }, canvas),
        el('details', {}, el('summary', { text: 'Tabella dei valori' }), table([
            { label: spec.labelHeader, value: index => longLabels[index] },
            { label: spec.unit, value: index => spec.format(spec.values[index]), numeric: true },
        ], spec.values.map((_, index) => index))));
    // drawn once the figure is in the page, so Chart.js can measure it
    requestAnimationFrame(() => drawChart(canvas, spec, longLabels));
    return figure;
}

function drawChart(canvas, spec, longLabels) {
    if (!canvas.isConnected) {
        return;
    }
    releaseDetachedCharts();
    if (typeof Chart === 'undefined') {
        canvas.replaceWith(el('p', { class: 'muted', text: 'Grafico non disponibile: i valori sono nella tabella.' }));
        return;
    }
    const style = getComputedStyle(document.documentElement);
    const css = name => style.getPropertyValue(name).trim();
    const color = css('--series-1');
    const dataset = spec.kind === 'bar'
        ? { data: spec.values, backgroundColor: color, borderRadius: { topLeft: 4, topRight: 4 },
            borderSkipped: 'start', categoryPercentage: 0.9, barPercentage: 0.85, maxBarThickness: 32 }
        : { data: spec.values, borderColor: color, backgroundColor: color, borderWidth: 2,
            pointRadius: spec.values.length > 40 ? 0 : 3, pointHoverRadius: 5, tension: 0 };
    liveCharts.add(new Chart(canvas, {
        type: spec.kind,
        data: { labels: spec.labels, datasets: [dataset] },
        options: {
            maintainAspectRatio: false,
            animation: false,
            locale: 'it-IT',
            interaction: { mode: 'index', intersect: false },
            plugins: {
                legend: { display: false },
                tooltip: { callbacks: {
                    title: items => longLabels[items[0].dataIndex],
                    label: item => `${spec.format(item.parsed.y)} ${spec.unit}`,
                } },
            },
            scales: {
                x: { grid: { display: false }, border: { color: css('--axis') },
                    ticks: { color: css('--text-2'), autoSkip: true, maxRotation: 0, autoSkipPadding: 12 } },
                y: { beginAtZero: true, grid: { color: css('--grid') }, border: { display: false },
                    ticks: { color: css('--text-2') }, title: { display: true, text: spec.unit, color: css('--text-2') } },
            },
        },
    }));
}

/** Frees the charts whose canvas has left the page: a chart left running would block the next one. */
function releaseDetachedCharts() {
    for (const chart of liveCharts) {
        if (!chart.canvas?.isConnected) {
            chart.destroy();
            liveCharts.delete(chart);
        }
    }
}

// ================================================================ shared state

let periods = null;
let cache = new Map();
let generation = 0;
let pendingOptions = {};

/** Answers that do not change until a write are asked only once. */
function cached(key, load) {
    if (!cache.has(key)) {
        const answer = load();
        cache.set(key, answer);
        answer.catch(() => cache.delete(key));
    }
    return cache.get(key);
}

const report = period => cached(`report:${period}`, () => api.getReport(period));
const selectedPeriod = () => $('period-select').value;

function goTo(view, options = {}) {
    pendingOptions = options;
    if (location.hash === `#${view}`) {
        route();
    } else {
        location.hash = view;
    }
}

// ================================================================ login and navigation

function showLogin(message) {
    api.logout();
    cache = new Map();
    periods = null;
    $('app-view').hidden = true;
    $('login-view').hidden = false;
    $('login-error').hidden = !message;
    fill($('login-error'), message ?? '');
    $('login-form').elements.username.focus();
}

$('login-form').addEventListener('submit', async event => {
    event.preventDefault();
    const form = event.target;
    const button = form.querySelector('button[type=submit]');
    button.disabled = true;
    $('login-error').hidden = true;
    try {
        await api.login(form.elements.username.value, form.elements.password.value);
        form.elements.password.value = '';
        await enterApp();
    } catch (error) {
        fill($('login-error'), errorMessage(error));
        $('login-error').hidden = false;
    } finally {
        button.disabled = false;
    }
});

for (const button of document.querySelectorAll('.demo-accounts button')) {
    button.addEventListener('click', () => {
        $('login-form').elements.username.value = button.dataset.user;
        $('login-form').elements.password.value = button.dataset.password;
        $('login-form').requestSubmit();
    });
}

$('logout').addEventListener('click', () => {
    history.replaceState(null, '', location.pathname);
    showLogin();
});

async function enterApp() {
    const session = api.session();
    $('login-view').hidden = true;
    $('app-view').hidden = false;
    fill($('user-name'), session.username);
    fill($('user-role'), ROLES[session.role]);
    for (const element of document.querySelectorAll('[data-role]')) {
        element.hidden = !api.can(element.dataset.role);
    }
    try {
        periods = await api.getPeriods();
    } catch (error) {
        fill($('content'), failure(error));
        return;
    }
    const years = periods.filter(period => period.length === 4).reverse();
    const option = period => el('option', { value: period, text: periodName(period) });
    fill($('period-select'),
        periods.filter(period => period === 'all').map(option),
        el('optgroup', { label: 'Anni' }, years.map(option)),
        years.map(year => el('optgroup', { label: `Mesi del ${year}` },
            periods.filter(period => period.startsWith(`${year}-`)).map(option))));
    // the dataset is an archive: the default is its most recent year
    $('period-select').value = years[0] ?? 'all';
    await route();
}

$('period-select').addEventListener('change', () => route());
window.addEventListener('hashchange', () => route());

const VIEWS = {
    panoramica: { show: showOverview, role: 'USER', usesPeriod: true },
    produzione: { show: showProduction, role: 'USER', usesPeriod: true },
    classifiche: { show: showRankings, role: 'USER', usesPeriod: true },
    meteo: { show: showWeather, role: 'ANALYST', usesPeriod: true },
    misurazioni: { show: showReadings, role: 'ANALYST', usesPeriod: false },
    blockchain: { show: showBlockchain, role: 'ANALYST', usesPeriod: false },
};

async function route() {
    if (!api.session()) {
        showLogin(periods ? 'La sessione è scaduta: accedi di nuovo.' : undefined);
        return;
    }
    if (!periods) {
        return;
    }
    const allowed = Object.keys(VIEWS).filter(name => api.can(VIEWS[name].role));
    let name = location.hash.slice(1);
    if (!allowed.includes(name)) {
        name = allowed[0];
        history.replaceState(null, '', `#${name}`);
    }
    for (const link of document.querySelectorAll('#nav a')) {
        if (link.dataset.view === name) {
            link.setAttribute('aria-current', 'page');
        } else {
            link.removeAttribute('aria-current');
        }
    }
    for (const section of document.querySelectorAll('.view')) {
        section.hidden = section.id !== `view-${name}`;
    }
    $('period-bar').hidden = !VIEWS[name].usesPeriod;
    if (VIEWS[name].usesPeriod) {
        showPeriodRange();
    }

    // a late answer of a previous view or period must not overwrite the page
    const mine = ++generation;
    const stillCurrent = () => mine === generation;
    const options = pendingOptions;
    pendingOptions = {};
    $('content').classList.add('refreshing');
    try {
        await VIEWS[name].show(stillCurrent, options);
    } finally {
        if (stillCurrent()) {
            $('content').classList.remove('refreshing');
        }
        releaseDetachedCharts();
    }
}

async function showPeriodRange() {
    fill($('period-range'));
    try {
        const { firstDay, lastDay } = await report(selectedPeriod());
        fill($('period-range'), `dati dal ${day(firstDay)} al ${day(lastDay)}`);
    } catch {
        // the view shows the error
    }
}

// ================================================================ overview and suggestions (Request Batch)

/**
 * The suggestion cards are the requesters of the Request Batch: each asks for its own answer through the
 * RequestSender, which sends them all with one call and hands each answer back to its card.
 */
async function showOverview(stillCurrent) {
    const period = selectedPeriod();
    const all = await report('all').catch(() => null);
    fill($('overview-tiles'), loading());

    const sender = new RequestSender(api);
    const yearScope = period.length === 7 ? period.slice(0, 4) : period;
    // a year or the whole dataset: compare its last month with data (the dataset ends in August 2022)
    const lastMonth = all?.lastDay.slice(0, 7) ?? '';
    const comparedMonth = period.length === 7 ? period
        : (period === 'all' || `${period}-12` > lastMonth ? lastMonth : `${period}-12`);
    fill($('suggestions'),
        suggestionCard('Giorni con la produzione più alta',
            sender.addRequest('BEST_DAYS', { period, limit: 5 }), bestDays),
        suggestionCard(yearScope === 'all' ? 'Mese più produttivo del dataset' : `Mese più produttivo del ${yearScope}`,
            sender.addRequest('BEST_MONTH', { period: yearScope }), bestMonth),
        suggestionCard(`${month(comparedMonth)} rispetto all'anno prima`,
            sender.addRequest('MONTH_VS_PREVIOUS_YEAR', { month: comparedMonth }), comparison,
            `Nessun confronto possibile: il dataset non ha dati di ${formats.month.format(calendar(previousYear(comparedMonth)))}.`),
        api.can('ANALYST')
            ? suggestionCard('Condizione meteo più produttiva',
                sender.addRequest('BEST_WEATHER', { period }), bestWeather)
            : null);
    const batch = sender.flush();

    try {
        const data = await report(period);
        if (!stillCurrent()) {
            return;
        }
        const [peakHour, peakWh] = Object.entries(data.hourlyAverageWh)
            .reduce((best, entry) => entry[1] > best[1] ? entry : best, ['0', -1]);
        fill($('overview-tiles'),
            tile('Produzione totale', kWh(data.totalWh, 0)),
            tile('Media giornaliera', kWh(data.dailyAverageWh)),
            tile('Giorni con dati', number(data.daysWithData)),
            tile('Ora più produttiva in media', hourRange(peakHour), `${wh(peakWh)} in media`));
    } catch (error) {
        fill($('overview-tiles'), failure(error));
    }
    await batch;
}

/** A card filled with the answer of one batch item; notFound, if given, replaces the generic text of a 404. */
function suggestionCard(title, answer, render, notFound) {
    const body = el('div', {}, loading());
    answer.then(result => fill(body, render(result)),
        error => fill(body, error.status === 404 && notFound
            ? el('p', { class: 'muted', text: notFound })
            : el('p', { class: 'error', text: errorMessage(error) })));
    return card(title, body);
}

const bestDays = result => el('ol', {}, Object.entries(result).map(([date, energy]) =>
    el('li', {}, `${day(date)}: `, el('strong', { text: kWh(energy) }))));

function bestMonth(result) {
    const [best, energy] = Object.entries(result)[0];
    return [el('p', { class: 'big', text: month(best) }), el('p', {}, `${kWh(energy, 0)} in totale`)];
}

function comparison(result) {
    const [[current, energy], [previous, previousEnergy]] = Object.entries(result);
    const change = previousEnergy > 0 ? (energy - previousEnergy) / previousEnergy * 100 : null;
    const trend = change === null ? 'variazione non calcolabile (anno precedente senza produzione)'
        : `${change >= 0 ? '▲ +' : '▼ '}${number(change, 1)}%`;
    return [
        el('p', { class: 'big', text: trend }),
        el('p', {}, `${month(current)}: ${kWh(energy, 0)}`),
        el('p', { class: 'muted' }, `${month(previous)}: ${kWh(previousEnergy, 0)}`),
    ];
}

function bestWeather(result) {
    const [type, energy] = Object.entries(result)[0];
    return [el('p', { class: 'big', text: weather(type) }),
        el('p', {}, `${wh(energy)} ogni 15 minuti in media, nelle ore di luce`)];
}

// ================================================================ production

async function showProduction(stillCurrent) {
    const container = $('production');
    fill(container, loading());
    let data;
    try {
        data = await report(selectedPeriod());
    } catch (error) {
        fill(container, failure(error));
        return;
    }
    if (!stillCurrent()) {
        return;
    }
    const hours = Object.entries(data.hourlyAverageWh);
    const totals = Object.entries(data.monthlyTotalWh);
    const averages = Object.entries(data.monthlyDailyAverageWh);
    const days = Object.entries(data.dailyWh);
    const oneDecimal = value => number(value, 1);
    fill(container,
        el('div', { class: 'tiles' },
            tile('Produzione totale', kWh(data.totalWh, 0)),
            tile('Media giornaliera', kWh(data.dailyAverageWh)),
            tile('Giorni con dati', number(data.daysWithData))),
        chartFigure({
            title: 'Produzione media per ora del giorno',
            note: 'Somma delle 4 misurazioni dell\'ora, media sui giorni con dati. Orari senza ora legale: '
                + 'il mezzogiorno solare cade verso le 11.',
            kind: 'bar', labels: hours.map(([hour]) => hour), longLabels: hours.map(([hour]) => hourRange(hour)),
            labelHeader: 'Ora', values: hours.map(([, value]) => value), unit: 'Wh', format: value => number(value),
        }),
        // a chart with a single bar says nothing more than the tiles: shown only with two months or more
        totals.length > 1 ? chartFigure({
            title: 'Produzione totale per mese', kind: 'bar',
            labels: totals.map(([key]) => shortMonth(key)), longLabels: totals.map(([key]) => month(key)),
            labelHeader: 'Mese', values: totals.map(([, value]) => value / 1000), unit: 'kWh',
            format: value => number(value),
        }) : null,
        averages.length > 1 ? chartFigure({
            title: 'Produzione media giornaliera per mese',
            note: 'Totale del mese diviso per i giorni con dati: i mesi con interruzioni restano confrontabili.',
            kind: 'bar', labels: averages.map(([key]) => shortMonth(key)), longLabels: averages.map(([key]) => month(key)),
            labelHeader: 'Mese', values: averages.map(([, value]) => value / 1000), unit: 'kWh', format: oneDecimal,
        }) : null,
        chartFigure({
            title: 'Produzione di ogni giorno', note: 'I giorni senza dati (interruzioni della serie) non compaiono.',
            kind: 'line', labels: days.map(([date]) => day(date)), labelHeader: 'Giorno',
            values: days.map(([, value]) => value / 1000), unit: 'kWh', format: oneDecimal,
        }));
}

// ================================================================ rankings

async function showRankings(stillCurrent) {
    const container = $('rankings');
    fill(container, loading());
    let data;
    try {
        data = await report(selectedPeriod());
    } catch (error) {
        fill(container, failure(error));
        return;
    }
    if (!stillCurrent()) {
        return;
    }
    // with the right to read the readings, a day leads to its readings
    const dayCell = ([date]) => api.can('ANALYST')
        ? el('a', { href: '#misurazioni', title: 'Apri le misurazioni del giorno', text: day(date),
            onclick: event => {
                event.preventDefault();
                goTo('misurazioni', { date });
            } })
        : day(date);
    const ranking = (title, entries, labelHeader, label, unit, value) => card(title, table([
        { label: '#', value: entry => String(entries.indexOf(entry) + 1), numeric: true },
        { label: labelHeader, value: label },
        { label: unit, value: ([, amount]) => value(amount), numeric: true },
    ], entries));
    fill(container,
        ranking('Giorni con la produzione più alta', Object.entries(data.topProductionDays), 'Giorno', dayCell,
            'kWh', amount => number(amount / 1000, 1)),
        ranking('Ore con la produzione più alta', Object.entries(data.topProductionHours), 'Ora',
            ([label]) => hourSlot(label), 'Wh', amount => number(amount)),
        ranking('Giorni con la radiazione solare più alta', Object.entries(data.topRadiationDays), 'Giorno', dayCell,
            'Wh/m²', amount => number(amount, 1)),
        ranking('Ore con la radiazione solare più alta', Object.entries(data.topRadiationHours), 'Ora',
            ([label]) => hourSlot(label), 'W/m² (GHI medio)', amount => number(amount, 1)));
}

// ================================================================ weather (analyst and administrator)

async function showWeather(stillCurrent) {
    const container = $('weather');
    fill(container, loading());
    let data;
    try {
        data = await cached(`weather:${selectedPeriod()}`, () => api.getWeather(selectedPeriod()));
    } catch (error) {
        fill(container, failure(error));
        return;
    }
    if (!stillCurrent()) {
        return;
    }
    const entries = Object.entries(data);
    fill(container, chartFigure({
        title: 'Produzione media ogni 15 minuti per condizione meteo',
        note: 'Solo le misurazioni con il sole sopra l\'orizzonte: di notte la produzione è sempre zero.',
        kind: 'bar', labels: entries.map(([type]) => weather(type)), labelHeader: 'Condizione',
        values: entries.map(([, value]) => value), unit: 'Wh', format: value => number(value),
    }));
}

// ================================================================ readings of a day (analyst; writes: administrator)

/** The values of a reading, with the limits checked by the server. */
const FIELDS = [
    { name: 'energyWh', label: 'Energia (Wh)', integer: true, min: 0, initial: 0 },
    { name: 'ghi', label: 'GHI (W/m²)', min: 0, initial: 0 },
    { name: 'temperature', label: 'Temperatura (°C)', min: -90, max: 60, initial: 15 },
    { name: 'sun', label: 'Sole sopra l\'orizzonte', boolean: true, initial: false },
    { name: 'weatherType', label: 'Condizione meteo', choice: [1, 2, 3, 4, 5], initial: 1 },
];
let dialogAction = null;

$('day-form').addEventListener('submit', event => {
    event.preventDefault();
    fill($('write-result'));
    loadDay($('day-input').value);
});
$('new-reading').addEventListener('click', () => openCreate());
$('reading-cancel').addEventListener('click', () => $('reading-dialog').close());
$('reading-form').addEventListener('submit', event => {
    event.preventDefault();
    save();
});

async function showReadings(stillCurrent, options) {
    const all = await report('all').catch(() => null);
    $('day-input').min = all?.firstDay ?? '';
    $('day-input').value = options.date ?? ($('day-input').value || all?.lastDay || '');
    fill($('write-result'));
    await loadDay($('day-input').value);
}

async function loadDay(date) {
    const container = $('day-readings');
    fill($('reading-history'));
    fill(container, loading());
    let readings;
    try {
        readings = await api.getDayReadings(date);
    } catch (error) {
        fill(container, failure(error));
        return;
    }
    if (readings.length === 0) {
        fill(container, el('p', { class: 'message' },
            `Nessuna misurazione il ${longDay(date)}: il giorno non ha dati (per esempio un'interruzione della serie).`));
        return;
    }
    const total = readings.reduce((sum, reading) => sum + reading.energyWh, 0);
    const canWrite = api.can('ADMIN');
    fill(container,
        el('p', {}, el('strong', { text: longDay(date) }), ` — ${readings.length} misurazioni, ${kWh(total)} prodotti`),
        chartFigure({
            title: 'Energia prodotta ogni 15 minuti', kind: 'line', labels: readings.map(reading => time(reading.time)),
            labelHeader: 'Ora', values: readings.map(reading => reading.energyWh), unit: 'Wh', format: value => number(value),
        }),
        card('Misurazioni', table([
            { label: 'Ora', value: reading => time(reading.time) },
            { label: 'Energia (Wh)', value: reading => number(reading.energyWh), numeric: true },
            { label: 'GHI (W/m²)', value: reading => number(reading.ghi, 1), numeric: true },
            { label: 'Temp. (°C)', value: reading => number(reading.temperature, 1), numeric: true },
            { label: 'Sole', value: reading => reading.sun ? 'sì' : 'no' },
            { label: 'Meteo', value: reading => weather(reading.weatherType) },
            { label: 'Correzioni', numeric: true,
                value: reading => reading.revision > 0 ? badge('warning', '✎', String(reading.revision)) : '0' },
            { label: '', value: reading => el('span', { class: 'row-actions' },
                el('button', { type: 'button', class: 'small', onclick: () => showHistory(reading.id), text: 'Storico' }),
                canWrite ? el('button', { type: 'button', class: 'small', onclick: () => openCorrect(reading),
                    text: 'Correggi' }) : null,
                canWrite && reading.revision > 0 ? el('button', { type: 'button', class: 'small',
                    onclick: () => undo(reading), text: 'Annulla correzione' }) : null) },
        ], readings)));
}

async function showHistory(id) {
    const container = $('reading-history');
    fill(container, loading());
    container.scrollIntoView({ behavior: 'smooth', block: 'start' });
    let states;
    try {
        states = await api.getHistory(id);
    } catch (error) {
        fill(container, failure(error));
        return;
    }
    // states: the current one, then the state before each correction, newest first
    const [current, ...previous] = states;
    const rows = previous.map((state, index) => ({ state, after: states[index] }));
    fill(container, card(`Storico della misurazione delle ${time(current.time)} del ${day(current.time.slice(0, 10))}`,
        rows.length === 0
            ? el('p', { class: 'muted', text: 'Nessuna correzione: i valori sono quelli originali.' })
            : table([
                // a memento keeps the state before a correction: revision r is replaced by correction r + 1
                { label: 'Correzione', value: row => `n. ${row.state.revision + 1}`, numeric: true },
                { label: 'Quando', value: row => instant(row.state.changedAt) },
                { label: 'Chi', value: row => row.state.changedBy },
                { label: 'Cosa è cambiato', value: row => changes(row.state, row.after) },
            ], rows)));
}

function changes(before, after) {
    const display = (field, value) => field.boolean ? (value ? 'sì' : 'no') : field.choice ? weather(value) : String(value);
    const differences = FIELDS.filter(field => before[field.name] !== after[field.name])
        .map(field => `${field.label}: ${display(field, before[field.name])} → ${display(field, after[field.name])}`);
    return differences.length ? differences.join('; ') : 'nessun valore';
}

function openCorrect(reading) {
    dialogAction = { kind: 'correct', reading };
    openDialog(`Correggi la misurazione delle ${time(reading.time)}`,
        `${longDay(reading.time.slice(0, 10))}. I valori precedenti restano nello storico.`, reading, null);
}

function openCreate() {
    dialogAction = { kind: 'create' };
    openDialog('Nuova misurazione',
        'Orario a multipli di 15 minuti, non nel futuro e non già occupato da un\'altra misurazione.',
        Object.fromEntries(FIELDS.map(field => [field.name, field.initial])), `${$('day-input').value}T12:00`);
}

function openDialog(title, note, values, startTime) {
    fill($('reading-dialog-title'), title);
    fill($('reading-dialog-note'), note);
    $('reading-error').hidden = true;
    fill($('reading-fields'),
        startTime !== null ? el('label', {}, 'Orario',
            el('input', { type: 'datetime-local', name: 'time', required: true, step: 900, value: startTime })) : null,
        FIELDS.map(field => {
            if (field.boolean) {
                return el('label', { class: 'check' },
                    el('input', { type: 'checkbox', name: field.name, checked: Boolean(values[field.name]) }), field.label);
            }
            if (field.choice) {
                return el('label', {}, field.label, el('select', { name: field.name }, field.choice.map(choice =>
                    el('option', { value: choice, selected: choice === values[field.name], text: `${choice} – ${weather(choice)}` }))));
            }
            return el('label', {}, field.label, el('input', { type: 'number', name: field.name, required: true,
                value: values[field.name], min: field.min, max: field.max, step: field.integer ? 1 : 'any' }));
        }));
    $('reading-save').disabled = false;
    $('reading-dialog').showModal();
}

async function save() {
    const form = $('reading-form');
    if (!form.reportValidity()) {
        return;
    }
    const values = Object.fromEntries(FIELDS.map(field => [field.name,
        field.boolean ? form.elements[field.name].checked : Number(form.elements[field.name].value)]));
    $('reading-save').disabled = true;
    $('reading-error').hidden = true;
    try {
        const reading = dialogAction.kind === 'create'
            ? await api.createReading({ time: form.elements.time.value, ...values })
            : await api.correctReading(dialogAction.reading.id, values);
        $('reading-dialog').close();
        await afterWrite(reading, dialogAction.kind === 'create' ? 'Misurazione inserita' : 'Correzione salvata');
    } catch (error) {
        fill($('reading-error'), errorMessage(error));
        $('reading-error').hidden = false;
        $('reading-save').disabled = false;
    }
}

async function undo(reading) {
    if (!confirm(`Annullare l'ultima correzione della misurazione delle ${time(reading.time)}?`)) {
        return;
    }
    try {
        await afterWrite(await api.undoCorrection(reading.id), 'Correzione annullata');
    } catch (error) {
        fill($('write-result'), failure(error));
    }
}

/** Shows the outcome of a write and reloads the day; the analyses kept by the page are outdated now. */
async function afterWrite(reading, what) {
    cache = new Map();
    const date = reading.time.slice(0, 10);
    fill($('write-result'), el('div', { class: 'message ok', role: 'status' },
        el('p', {}, el('strong', { text: `${what}: ` }),
            `misurazione delle ${time(reading.time)} del ${day(date)}, correzioni in vigore: ${reading.revision}.`),
        el('p', {}, 'La nuova impronta del giorno viene registrata sulla blockchain. ', el('button', {
            type: 'button', class: 'small', text: 'Verifica il giorno', onclick: () => goTo('blockchain', { date }),
        }))));
    $('day-input').value = date;
    await loadDay(date);
}

// ================================================================ blockchain (analyst and administrator)

const RESULTS = {
    INTACT: ['good', '✓', 'Intatto', 'Le misurazioni di oggi danno la stessa impronta registrata sulla blockchain.'],
    ALTERED: ['critical', '✕', 'Alterato',
        'Le misurazioni non danno più l\'impronta registrata: qualcuno le ha cambiate senza passare dal server.'],
    PENDING: ['warning', '◷', 'In attesa',
        'L\'ultima versione del giorno non è ancora stata registrata: il server riprova da solo.'],
    NOT_ANCHORED: ['neutral', '–', 'Mai registrato', 'Per questo giorno non c\'è nessuna impronta.'],
};

$('verify-form').addEventListener('submit', event => {
    event.preventDefault();
    verify($('verify-input').value);
});

async function showBlockchain(stillCurrent, options) {
    const all = await report('all').catch(() => null);
    $('verify-input').min = all?.firstDay ?? '';
    $('verify-input').value = options.date ?? ($('verify-input').value || all?.lastDay || '');
    fill($('verification'));
    if (options.date) {
        await verify(options.date);
    }
}

async function verify(date) {
    const container = $('verification');
    fill(container, loading('Verifica in corso…'));
    let result;
    try {
        result = await api.verifyDay(date);
    } catch (error) {
        fill(container, failure(error));
        return;
    }
    const [kind, symbol, label, explanation] = RESULTS[result.status] ?? RESULTS.NOT_ANCHORED;
    const sepolia = /sepolia/i.test(result.network ?? '');
    fill(container, card(`Verifica di ${longDay(result.day)}`,
        el('p', {}, badge(kind, symbol, label), ` ${explanation}`),
        el('dl', { class: 'facts' },
            el('dt', { text: 'Impronta calcolata ora' }), el('dd', { class: 'mono', text: result.computedRoot ?? '–' }),
            el('dt', { text: 'Impronta registrata' }), el('dd', { class: 'mono', text: result.anchoredRoot ?? '–' }),
            el('dt', { text: 'Registrata il' }), el('dd', { text: instant(result.anchoredAt) }),
            el('dt', { text: 'Versioni sulla blockchain' }), el('dd', { text: number(result.version) }),
            el('dt', { text: 'Transazione' }), el('dd', {}, result.txHash
                ? (sepolia
                    ? el('a', { href: `https://sepolia.etherscan.io/tx/${result.txHash}`, target: '_blank',
                        rel: 'noopener', class: 'mono', text: shortHash(result.txHash) })
                    : el('code', { title: result.txHash, text: shortHash(result.txHash) }))
                : '–'),
            el('dt', { text: 'Nodo' }), el('dd', { class: 'mono', text: result.network }))));
}

// a reload keeps the session of this tab, as long as the token has not expired
if (api.session()) {
    enterApp();
} else {
    showLogin();
}
