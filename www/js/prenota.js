'use strict';
// Motore di prenotazione: legge le impostazioni salvate dall'app (app_login, app_prenotazioni).
(function () {
  const BASE = 'https://inforyouwebgw.teamsystem.com/api/v1';
  const IYES_URL = 'http://2.40.178.26:65432'; // server della palestra: l'app WellTeam lo manda in ogni richiesta (header IYESUrl)
  const COMPANY_ID = 2;
  // AppToken della palestra (uguale per tutti gli utenti): incollalo qui UNA volta, tra gli apici.
  // Indirizzo dello script del foglio Google per la licenza (vuoto = controllo licenza spento).
  const LICENZA_URL = 'https://script.google.com/macros/s/AKfycbwMCurwGq2qFUc_44W21RVOS_G8R04BgF42kqHh7516w_u2RwyZByBZMr1uBdvWJAU/exec';
  const VERSIONE = 'R 1';
  const APP_TOKEN = '3A78BDD94D2ED1FF38EA087DAEA2986815C940C3F499D82476FA482316C28159C0170A55F60AF3D1E50EE74D64E4D6A1458F64439B8E61CC74FC6B0B8BAC4A0E1542ECF476B6F3F6D5DC87DAAA06E456FFC24EDA465BDBFCECEE3340BA8264B099B0E8A785E327696030B5AA12BC0CE070950B340C6AB9C0829CDC585439C2D6DAA539B57502039365E7BE414306745429B1BED3BE0B5B547207A96A325526E1';
  // Elenco dei corsi della palestra (codice -> nome). Si aggiorna da solo a ogni lettura delle lezioni.
  const CATALOGO_BASE = { 42: 'ACQUATONE', 43: 'HIDROBIKE', 44: 'ACQUAENERGY', 45: 'ACQUAGAG', 46: 'ACQUACIRCUIT', 53: 'WALKING', 54: 'LATIN FIT', 55: 'FUNCTIONAL TRAINING', 56: 'INDOOR CYCLING', 57: 'INDOOR ROWING', 59: 'POSTURAL TRAINING', 60: 'POSTURAL PILATES', 61: 'TOTAL WORKOUT', 62: 'STEP FUNCTIONAL', 63: 'STRETCH BAR', 64: 'CARDIOMIX POWER', 65: 'YOGA', 80: 'SPA', 93: 'ACQUATONE & HYDROBIKE', 95: 'PILATES MAT', 96: 'PILATES CLASS', 99: 'ACQUASTEP & HYDROBIKE', 100: 'INDOOR ROWING 2' };
  const catalogo = () => {
    const srv = leggi('app_catalogo', {});
    const out = { ...CATALOGO_BASE, ...srv };
    // se un nome e' passato a un altro codice, tolgo il vecchio codice dall'elenco
    const nomi = new Set(Object.values(srv).map((n) => String(n).trim().toLowerCase()));
    Object.keys(CATALOGO_BASE).forEach((id) => { if (!(id in srv) && nomi.has(CATALOGO_BASE[id].toLowerCase())) delete out[id]; });
    return out;
  };
  function aggiornaCatalogo(items) {
    const c = leggi('app_catalogo', {});
    let mod = false;
    items.forEach((x) => { if (x.ServiceDescription && c[x.IDServizio] !== x.ServiceDescription) { c[x.IDServizio] = x.ServiceDescription; mod = true; } });
    if (mod) localStorage.setItem('app_catalogo', JSON.stringify(c));
  }
  const TENTATIVI = 20, PAUSA = 250;     // 20 tentativi, uno ogni 250 ms
  const GIORNO = { Domenica: 0, Lunedì: 1, Martedì: 2, Mercoledì: 3, Giovedì: 4, Venerdì: 5, Sabato: 6 };
  const NOMI = Object.keys(GIORNO);      // l'indice coincide con Date.getDay()
  const $ = (id) => document.getElementById(id);
  const pad = (n) => String(n).padStart(2, '0');
  const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const leggi = (k, d) => { try { return JSON.parse(localStorage.getItem(k)) || d; } catch { return d; } };
  const tokenApp = () => String(APP_TOKEN.indexOf('INCOLLA') < 0 ? APP_TOKEN : (leggi('app_login', {}).appToken || '')).replace(/\s+/g, '');
  let attivo = false, trigger = null, audio = null, sirena = null, wl = null;
  let sfasamento = 0; // ms: orologio del server meno orologio del telefono (corretto solo se supera 2 s)
  const adesso = () => Date.now() + sfasamento;

  function log(t, err, quando) {
    const testo = `${new Date(quando || Date.now()).toLocaleTimeString('it-IT')} ${t}`;
    ['run-log', 'test-log'].forEach((id) => {
      const ul = $(id); if (!ul) return;
      const li = document.createElement('li');
      li.textContent = testo;
      if (err) li.className = 'run-err';
      ul.prepend(li);
      while (ul.children.length > 60) ul.lastChild.remove();
    });
  }

  // ---------- rete ----------
  async function http(metodo, percorso, { corpo, auth } = {}) {
    const headers = { Accept: 'application/json', 'Accept-Language': 'en', 'Content-Type': 'application/json', AppToken: tokenApp(), IYESUrl: IYES_URL };
    if (auth) headers.AuthToken = auth;
    const url = BASE + percorso;
    const cap = window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.CapacitorHttp;
    if (cap) {
      const r = await cap.request({ url, method: metodo, headers, data: corpo, connectTimeout: 8000, readTimeout: 8000 });
      let json = r.data;
      if (typeof json === 'string') { try { json = JSON.parse(json); } catch { throw new Error('Risposta non valida dal server'); } }
      const d = r.headers && (r.headers.Date || r.headers.date);
      return { json, serverMs: d ? Date.parse(d) : null };
    }
    const r = await fetch(url, { method: metodo, headers, body: corpo ? JSON.stringify(corpo) : undefined });
    const d = r.headers.get('date');
    return { json: await r.json(), serverMs: d ? Date.parse(d) : null };
  }

  async function login() {
    const a = leggi('app_login', {});
    const q = new URLSearchParams({ login: a.username, password: a.password, companyid: String(COMPANY_ID) });
    const { json, serverMs } = await http('GET', `/security/authenticate?${q}`);
    if (!json.Successful || !json.Item) throw new Error('Login fallito: ' + (json.Comment || json.ErrorMessage || 'controlla account e password'));
    return { token: json.Item, serverMs };
  }

  async function elenco(token, da, a) {
    const corpo = { CompanyID: COMPANY_ID, StartDate: `${da}T00:00:00`, EndDate: `${a}T23:30:00`, TimeStart: `${da}T06:00:00`, TimeEnd: `${da}T23:30:00`, Types: [] };
    return ((await http('POST', '/webbooking/listwithmine', { corpo, auth: token })).json.Items) || [];
  }

  const corpoPrenotazione = (l) => {
    const g = String(l.DateLesson).slice(0, 10);
    return { BookNr: 1, BookingID: l.IDServizio, IDDurata: l.IDDurata ?? 0, EndTime: `${g}T${String(l.EndTime).slice(11)}`, IDLesson: l.IDLesson, Note: '', StartTime: `${g}T${String(l.StartTime).slice(11)}`, Type: l.Type ?? 0 };
  };
  const descrivi = (l) => `${NOMI[new Date(String(l.DateLesson).slice(0, 10) + 'T12:00:00').getDay()]} ${String(l.DateLesson).slice(8, 10)}/${String(l.DateLesson).slice(5, 7)} ${String(l.StartTime).slice(11, 16)}`;

  async function tentativi(token, l, t) {
    const scadenza = t.getTime() + 60000;   // 20 tentativi veloci, poi uno ogni 2 s fino a 1 minuto dopo la partenza
    for (let i = 1; attivo && (i <= TENTATIVI || adesso() < scadenza); i++) {
      try {
        const { json } = await http('POST', '/webbooking/book', { corpo: corpoPrenotazione(l), auth: token });
        log(`${descrivi(l)} - tentativo ${i}: ${json.Successful ? 'OK' : (json.Comment || 'no')}`, !json.Successful);
        if (json.Successful) return true;
        l._motivo = json.Comment || 'Prenotazione rifiutata dal server';
      } catch { log(`${descrivi(l)} - tentativo ${i}: errore di rete`, true); l._motivo = 'Errore di rete (WellTeam non raggiungibile)'; }
      await sleep(i < TENTATIVI ? PAUSA : 2000);
    }
    return false;
  }

  // ---------- calendario ----------
  // Ogni prenotazione: { corso, nome, day, startTime, endTime, pDay, pTime }
  //   day/startTime = giorno e ora in cui si svolge il corso; pDay/pTime = quando parte la prenotazione.
  const prenotazioni = () => leggi('app_prenotazioni', []);
  function triggerRiga(r, da) {
    const [h, m] = String(r.pTime).split(':').map(Number);
    const t = new Date(da); t.setHours(h, m, 0, 0);
    t.setDate(t.getDate() + ((GIORNO[r.pDay] - t.getDay() + 7) % 7));
    if (t <= da) t.setDate(t.getDate() + 7);
    return t;
  }
  function prossimoTrigger(da = new Date(adesso())) {
    let best = null;
    for (const r of prenotazioni()) {
      if (!(r.pDay in GIORNO) || !r.pTime) continue;
      const t = triggerRiga(r, da);
      if (!best || t < best) best = t;
    }
    return best;
  }

  // Per ogni prenotazione che parte all'istante t (o tutte, nella prova) cerca la lezione: corso, giorno e ora di inizio.
  function daPrenotare(items, t, tutte) {
    const out = [], mancanti = [];
    for (const r of prenotazioni()) {
      if (!tutte && (!(r.pDay in GIORNO) || triggerRiga(r, new Date(t.getTime() - 1000)).getTime() !== t.getTime())) continue;
      const corso = Number(r.corso) || 57;
      let best = null, presente = false;
      for (const x of items) {
        if (x.IDServizio !== corso && !(r.nome && String(x.ServiceDescription || '').trim().toLowerCase() === String(r.nome).trim().toLowerCase())) continue;
        const ora = String(x.StartTime).slice(11, 16);
        const inizio = new Date(`${String(x.DateLesson).slice(0, 10)}T${ora}:00`);
        if (inizio <= t || NOMI[inizio.getDay()] !== r.day || ora !== r.startTime) continue;
        if (x.IsUserPresent) { presente = true; continue; }
        if (!best || inizio < best.inizio) best = { x, inizio };
      }
      if (best) { if (!out.includes(best.x)) out.push(best.x); }
      else if (!presente) mancanti.push(`${r.nome || 'corso ' + corso} ${r.day} ${r.startTime}`);
    }
    return { out, mancanti };
  }

  // Confronta le prenotazioni salvate con le lezioni reali della palestra (prossimi 7 giorni)
  // e aggiorna l'elenco dei corsi (codici e nomi) letto dal server.
  async function aggiornaCorsi() {
    const m = mancanze(); if (m) return { ok: false, errore: m };
    try {
      const t = new Date();
      const l = await login();
      const fine = new Date(t); fine.setDate(fine.getDate() + 7);
      const items = await elenco(l.token, ymd(t), ymd(fine));
      aggiornaCatalogo(items);
      const stessa = (x, r) => x.IDServizio === (Number(r.corso) || 57) ||
        (r.nome && String(x.ServiceDescription || '').trim().toLowerCase() === String(r.nome).trim().toLowerCase());
      const esiti = prenotazioni().map((r) => {
        let trovata = false, presente = false; const alt = [];
        for (const x of items) {
          if (!stessa(x, r)) continue;
          const ora = String(x.StartTime).slice(11, 16);
          const inizio = new Date(`${String(x.DateLesson).slice(0, 10)}T${ora}:00`);
          if (NOMI[inizio.getDay()] === r.day && ora === r.startTime) { if (x.IsUserPresent) presente = true; else trovata = true; }
          else { const e = `${NOMI[inizio.getDay()]} ${ora}`; if (!alt.includes(e)) alt.push(e); }
        }
        return { trovata, presente, alt };
      });
      return { ok: true, esiti, lezioni: items.length, corsi: new Set(items.map((x) => x.IDServizio)).size };
    } catch (e) { return { ok: false, errore: e.message }; }
  }

  async function leggiLezioni(t, tutte) {
    const l = await login();
    if (l.serverMs) {
      const s = l.serverMs - Date.now();
      sfasamento = Math.abs(s) > 2000 ? s + 500 : 0;
      log(`Scarto orologio rispetto al server: ${s} ms${sfasamento ? ' (corretto automaticamente)' : ''}`, Math.abs(s) > 2000);
    }
    const fine = new Date(t); fine.setDate(fine.getDate() + 7);
    const items = await elenco(l.token, ymd(t), ymd(fine));
    aggiornaCatalogo(items);
    const d = daPrenotare(items, t, tutte);
    return { token: l.token, items, lezioni: d.out, mancanti: d.mancanti };
  }

  async function prepara(t) {
    let ultimo;
    while (adesso() < t.getTime() - 3000) {
      if (!attivo) throw new Error('fermato');
      try { return await leggiLezioni(t); } catch (e) { ultimo = e; log(e.message, true); await sleep(8000); }
    }
    throw ultimo || new Error('preparazione non riuscita');
  }

  async function attendi(ms) {
    for (;;) {
      if (!attivo) throw new Error('fermato');
      const r = ms - adesso();
      if (r <= 0) return;
      if (r > 1000) await sleep(Math.min(r - 500, 1000));
      else if (r > 30) await sleep(r - 25);
    }
  }

  async function recupera(t) {
    const fine = t.getTime() + 120000;
    while (attivo && adesso() < fine) {
      try { return await leggiLezioni(t); } catch (e) { log(e.message, true); await sleep(5000); }
    }
    return null;
  }

  async function ciclo() {
    try {
      while (attivo) {
        const t = trigger = prossimoTrigger();
        if (!t) { log('Nessun giorno di prenotazione impostato.', true); break; }
        log(`Prossima partenza: ${NOMI[t.getDay()]} ${pad(t.getHours())}:${pad(t.getMinutes())}`);
        await attendi(t.getTime() - 90000);
        let p;
        try { p = await prepara(t); }
        catch (e) {
          if (!attivo) break;
          allarme('WellTeam non risponde: ' + e.message);
          notifica('Prenotazione corso', 'WellTeam non risponde: prenotazione non ancora effettuata');
          p = await recupera(t);   // continua a provare fino a 2 minuti dopo la partenza
          if (!p) { await sleep(2000); continue; }
        }
        p.mancanti.forEach((m) => log('Lezione non trovata: ' + m, true));
        if (!p.lezioni.length) { log('Niente da prenotare (già prenotato o lezione non trovata).'); await attendi(t.getTime() + 2000); continue; }
        log('Da prenotare: ' + p.lezioni.map(descrivi).join(' | '));
        await attendi(t.getTime());
        const esiti = await Promise.all(p.lezioni.map((l) => tentativi(p.token, l, t)));
        const falliti = p.lezioni.filter((_, i) => !esiti[i]);
        p.lezioni.forEach((l, i) => { if (esiti[i]) registraEsito(l, true, ''); });
        p.lezioni.forEach((l, i) => { if (esiti[i]) notifica('Prenotazione corso', `Prenotazione corso ${l.ServiceDescription} per ${giornoDi(l)} effettuata`); });
        if (falliti.length) {
          let items = [];
          try { items = await elenco(p.token, ymd(t), ymd(new Date(t.getTime() + 7 * 86400000))); } catch {}
          falliti.forEach((l) => {
            const x = items.find((i) => i.IDLesson === l.IDLesson);
            if (x && x.IsUserPresent) {
              log(`${descrivi(l)}: PRENOTATO ✔ (confermato dall'elenco)`);
              registraEsito(l, true, 'Confermata dall\'elenco di WellTeam');
              notifica('Prenotazione corso', `Prenotazione corso ${l.ServiceDescription} per ${giornoDi(l)} effettuata`);
            } else {
              registraEsito(l, false, l._motivo || 'Prenotazione non riuscita');
              allarme(`Prenotazione NON riuscita: ${descrivi(l)}`);
              notifica('Prenotazione corso', `Tentativi di prenotazione ${l.ServiceDescription} per ${giornoDi(l)} FALLITA!!`);
            }
          });
        }
        if (esiti.some(Boolean)) { log('PRENOTATO ✔'); navigator.vibrate && navigator.vibrate(300); }
        await sleep(2000);
      }
    } catch (e) { if (e.message !== 'fermato') log(e.message, true); }
    if (attivo) { attivo = false; rilascia(); window.dispatchEvent(new Event('prenota-stop')); }
  }

  // ---------- registro degli esiti (home e schermata LOG) ----------
  function registraEsito(l, ok, motivo) {   // solo modalita' browser: nell'app Android li scrive il servizio nativo
    try {
      const v = leggi('app_esiti', []);
      const d = String(l.DateLesson).slice(0, 10);
      v.push({ n: Date.now(), t: Date.now(), corso: l.ServiceDescription, giorno: giornoDi(l), data: `${d.slice(8, 10)}/${d.slice(5, 7)}`, ora: String(l.StartTime).slice(11, 16), ok, motivo });
      localStorage.setItem('app_esiti', JSON.stringify(v.slice(-100)));
    } catch {}
  }

  // ---------- notifica sul telefono ----------
  const LN = () => window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.LocalNotifications;
  let idNotifica = Math.floor(Date.now() / 1000) % 1000000;
  const giornoDi = (l) => NOMI[new Date(String(l.DateLesson).slice(0, 10) + 'T12:00:00').getDay()];
  async function notifica(titolo, testo) {
    const ln = LN();
    if (!ln) { log('Notifica (non disponibile fuori dall\'app): ' + testo); return; }
    try { await ln.schedule({ notifications: [{ id: ++idNotifica, title: titolo, body: testo, channelId: 'rowing' }] }); }
    catch (e) { log('Notifica non inviata: ' + e.message, true); }
  }
  async function preparaNotifiche() {
    const ln = LN(); if (!ln) return;
    try {
      await ln.requestPermissions();
      await ln.createChannel({ id: 'rowing', name: 'Prenotazioni Rowing', importance: 5, visibility: 1, vibration: true });
    } catch {}
  }

  // ---------- prenotazione nativa Android (funziona anche con l'app chiusa) ----------
  let _ka = null;
  // il plugin nativo e' esposto dal ponte Capacitor in window.Capacitor.Plugins.KeepAlive
  // (non memorizza mai "assente": il ponte puo' comparire dopo il caricamento della pagina)
  const KA = () => {
    if (_ka) return _ka;
    try {
      const C = window.Capacitor;
      if (!C) return null;
      let p = C.Plugins && C.Plugins.KeepAlive;
      if (!p && C.registerPlugin && ((C.isNativePlatform && C.isNativePlatform()) || (C.getPlatform && C.getPlatform() !== 'web'))) p = C.registerPlugin('KeepAlive');
      if (p) _ka = p;
    } catch { _ka = null; }
    return _ka || null;
  };
  async function nativo(nome, args) {
    const k = KA(); if (!k) return null;
    try { return await k[nome](args || {}); } catch (e) { log('Android (' + nome + '): ' + (e.message || e), true); return null; }
  }
  let ultimaConfig = '', ultimoReg = 0;
  const configNativa = () => { const a = leggi('app_login', {}); return JSON.stringify({ username: a.username || '', password: a.password || '', appToken: tokenApp(), prenotazioni: prenotazioni(), licenzaUrl: LICENZA_URL, attivazione: leggi('app_licenza', {}).serial || '', versione: VERSIONE }); };
  async function pushNativo(attiva) {
    const cfg = attiva ? configNativa() : '{}';
    ultimaConfig = cfg;
    const r = await nativo('imposta', { cfg: JSON.parse(cfg), attivo: attiva });
    if (attiva && r) {
      trigger = r.prossimo > 0 ? new Date(r.prossimo) : null;
      if (!r.esatta) log('Sveglia Android NON esatta: consenti "Sveglie e promemoria" all\'app.', true);
    }
    return r;
  }
  async function preparaNativo() {
    const s = await nativo('stato');
    if (!s) return;
    if (!s.batteria) { log('Imposta la batteria su "Senza restrizioni": premi Consenti nella finestra che si apre.', true); await nativo('impostazioni', { tipo: 'batteria' }); }
    else if (!s.esatta) { log('Consenti "Sveglie e promemoria" a questa app nella schermata che si apre.', true); await nativo('impostazioni', { tipo: 'sveglie' }); }
    if (!s.notifiche) log('Le notifiche sono disattivate per questa app: attivale nelle impostazioni.', true);
  }
  async function avviaNativo() {
    await pushNativo(true);
    log('Prenotazione attiva: parte da sola anche se chiudi l\'app.');
    log('Vers. ' + VERSIONE);
    preparaNativo();
  }
  async function leggiRegistro() {
    const r = await nativo('registro');
    if (!r || !r.righe) return;
    r.righe.filter((x) => x.n > ultimoReg).forEach((x) => { ultimoReg = Math.max(ultimoReg, x.n); log(x.m, x.e, x.t); });
  }
  setInterval(() => {
    if (!KA()) return;
    if (attivo && configNativa() !== ultimaConfig) pushNativo(true);
    leggiRegistro();
  }, 4000);

  // ---------- allarme e schermo ----------
  function beep() {
    if (!audio) return;
    const o = audio.createOscillator(), g = audio.createGain();
    o.frequency.value = 880; g.gain.value = 0.4; o.connect(g); g.connect(audio.destination);
    o.start(); o.stop(audio.currentTime + 0.4);
  }
  function allarme(testo) {
    log(testo, true);
    if ($('allarme')) { $('allarme-testo').textContent = testo; $('allarme').hidden = false; }
    clearInterval(sirena);
    sirena = setInterval(() => { beep(); navigator.vibrate && navigator.vibrate([400, 200, 400]); }, 1000);
  }
  async function tieniSveglio() { try { wl = await navigator.wakeLock.request('screen'); } catch {} }
  function rilascia() { try { wl && wl.release(); } catch {} wl = null; trigger = null; }
  document.addEventListener('visibilitychange', () => { if (attivo && document.visibilityState === 'visible') tieniSveglio(); });
  if ($('allarme-spegni')) $('allarme-spegni').addEventListener('click', () => { clearInterval(sirena); $('allarme').hidden = true; });

  // ---------- interfaccia pubblica ----------
  function mancanze() {
    const a = leggi('app_login', {});
    if (!a.username || !a.password) return 'Imposta account e password in "Imposta Login".';
    if (!tokenApp()) return 'Manca l\'AppToken: va incollato nel file js/prenota.js (APP_TOKEN).';
    if (!prenotazioni().length) return 'Imposta almeno una prenotazione.';
    return null;
  }
  async function avvia() {
    for (let i = 0; i < 40 && attivo && !KA(); i++) await sleep(100); // attende che Capacitor sia pronto
    if (!attivo) return;
    if (KA()) {
      const lic = await licenza();
      if (!lic.ok) { log(lic.msg, true); attivo = false; rilascia(); window.dispatchEvent(new CustomEvent('prenota-stop', { detail: lic.msg })); return; }
      avviaNativo();
    }
    else { log('Modalita\' browser: la prenotazione automatica con app chiusa NON e\' disponibile.', true); ciclo(); }
  }
  function start() {
    const m = mancanze();
    if (m) { log(m, true); return { ok: false, motivo: m }; }
    try { audio = audio || new (window.AudioContext || window.webkitAudioContext)(); audio.resume(); } catch {}
    tieniSveglio();
    preparaNotifiche();
    attivo = true;
    avvia();
    return { ok: true };
  }
  function stop() { attivo = false; rilascia(); if (KA()) pushNativo(false); log('Script fermato.'); }
  async function test() {
    const m = mancanze(); if (m) { log(m, true); return; }
    const t = new Date(); // la prova simula una partenza "adesso"
    log('Prova (come se la partenza fosse adesso): nessuna prenotazione verrà inviata.');
    notifica('Prova notifica', 'Le notifiche funzionano.');
    if (KA()) nativo('prova');
    try {
      const r = await leggiLezioni(t, true);
      log(`Lezioni trovate nel periodo: ${r.items.length}`);
      log(r.lezioni.length ? 'Prenoterei: ' + r.lezioni.map(descrivi).join(' | ') : 'Non c\'è nulla da prenotare.');
      log('Prova riuscita ✔');
    } catch (e) { log('Prova fallita: ' + e.message, true); }
  }
  async function prontoNativo() { for (let i = 0; i < 40 && !KA(); i++) await sleep(100); return !!KA(); }
  async function identita() {
    if (!(await prontoNativo())) return '';
    const r = await nativo('identita');
    return (r && r.seriale) || '';
  }
  async function licenza() {   // fuori dall'app Android (solo prove) il controllo e' spento
    if (!(await prontoNativo())) return { ok: true, stato: 'ok', msg: '', web: true };
    const r = await nativo('licenza', { url: LICENZA_URL, attivazione: leggi('app_licenza', {}).serial || '', versione: VERSIONE });
    return r || { ok: false, stato: 'offline', msg: 'Impossibile verificare la licenza: controlla la connessione a internet.' };
  }
  async function esiti() {
    if (KA()) { const r = await nativo('esiti'); return (r && r.esiti) || []; }
    return leggi('app_esiti', []);
  }
  window.Prenota = { start, stop, test, catalogo, aggiornaCorsi, identita, licenza, esiti, versione: VERSIONE };

  setInterval(() => {
    if (!$('run-count')) return;
    if (attivo && KA() && trigger && adesso() > trigger.getTime() + 2000) trigger = prossimoTrigger();
    if (!attivo || !trigger) { $('run-count').textContent = '--:--:--'; $('run-next').textContent = attivo ? 'Calcolo prossima partenza...' : 'Script non attivo'; return; }
    const s = Math.max(0, Math.floor((trigger - adesso()) / 1000));
    const g = Math.floor(s / 86400);
    $('run-count').textContent = `${g ? g + 'g ' : ''}${pad(Math.floor((s % 86400) / 3600))}:${pad(Math.floor((s % 3600) / 60))}:${pad(s % 60)}`;
    $('run-next').textContent = `Prossima partenza: ${NOMI[trigger.getDay()]} ${pad(trigger.getHours())}:${pad(trigger.getMinutes())}`;
  }, 250);

})();
