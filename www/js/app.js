document.addEventListener('DOMContentLoaded', () => {
    // Gestione viste
    const views = document.querySelectorAll('.view');

    function switchView(targetId) {
        views.forEach(v => v.classList.remove('active'));
        const targetView = document.getElementById(targetId);
        if (targetView) {
            targetView.classList.add('active');
            window.scrollTo(0, 0);
            document.querySelectorAll('.menu-voce').forEach(b => b.classList.toggle('active', b.getAttribute('data-target') === targetId));
            if (targetId === 'view-controllo') mostraControllo();
            if (targetId === 'view-home') { aggiornaHome(); mostraEsitiHome(); }
            if (targetId === 'view-log') mostraLog();
            if (targetId === 'view-login' || targetId === 'view-attivazione' || targetId === 'view-home') aggiornaLicenza();
        }
    }

    document.querySelectorAll('.menu-voce').forEach(b => {
        b.addEventListener('click', () => switchView(b.getAttribute('data-target')));
    });

    const giorniSettimana = ['Lunedì', 'Martedì', 'Mercoledì', 'Giovedì', 'Venerdì', 'Sabato', 'Domenica'];
    const pad = (n) => String(n).padStart(2, '0');

    function createDaySelect(selectedDay) {
        const select = document.createElement('select');
        const vuota = document.createElement('option');
        vuota.value = '';
        vuota.textContent = 'Giorno...';
        if (!selectedDay) vuota.selected = true;
        select.appendChild(vuota);
        giorniSettimana.forEach(g => {
            const opt = document.createElement('option');
            opt.value = g;
            opt.textContent = g;
            if (g === selectedDay) opt.selected = true;
            select.appendChild(opt);
        });
        return select;
    }

    // corso proposto di default: INDOOR ROWING
    function corsoDefault(catalogo) {
        const t = Object.entries(catalogo).find(([id, n]) => String(n).trim().toLowerCase() === 'indoor rowing');
        return t ? Number(t[0]) : 57;
    }

    function createCorsoSelect(selected, nome) {
        const select = document.createElement('select');
        select.className = 'corso-select';
        const catalogo = window.Prenota.catalogo();
        let sel = Number(selected) || corsoDefault(catalogo);
        if (!(sel in catalogo)) {
            // il codice non c'e' piu': cerco il corso per nome
            const t = nome && Object.entries(catalogo).find(([id, n]) => String(n).trim().toLowerCase() === String(nome).trim().toLowerCase());
            if (t) sel = Number(t[0]); else catalogo[sel] = nome || ('Corso ' + sel);
        }
        Object.entries(catalogo).sort((x, y) => x[1].localeCompare(y[1], 'it')).forEach(([id, n]) => {
            const opt = document.createElement('option');
            opt.value = id;
            opt.textContent = n;
            if (Number(id) === sel) opt.selected = true;
            select.appendChild(opt);
        });
        return select;
    }

    // dopo "Aggiorna Corsi" ricostruisce le caselle dei corsi gia' presenti, mantenendo la scelta
    function ricostruisciCorsi() {
        document.querySelectorAll('#pren-container .corso-select').forEach(sel => {
            const nome = sel.options[sel.selectedIndex] ? sel.options[sel.selectedIndex].textContent : '';
            sel.replaceWith(createCorsoSelect(sel.value, nome));
        });
    }

    function addOneHour(timeStr) {
        if (!timeStr) return '';
        const [h, m] = timeStr.split(':').map(Number);
        return `${pad((h + 1) % 24)}:${pad(m)}`;
    }

    // --- LOGICA FLAG ATTIVA / DISATTIVA SCRIPT ---
    const scriptStatusToggle = document.getElementById('script-status-toggle');
    const statusLabel = document.getElementById('status-label');

    const savedStatus = localStorage.getItem('script_active') === 'true';
    scriptStatusToggle.checked = savedStatus;
    updateStatusLabel(savedStatus);
    if (savedStatus) {
        const r = window.Prenota.start();
        if (!r.ok) spegniScript(r.motivo);
    }

    scriptStatusToggle.addEventListener('change', () => {
        const isActive = scriptStatusToggle.checked;
        localStorage.setItem('script_active', isActive);
        updateStatusLabel(isActive);
        if (isActive) {
            const r = window.Prenota.start();
            if (!r.ok) { spegniScript(r.motivo); return; }
        } else {
            window.Prenota.stop();
        }
        showToast(isActive ? 'Script attivato!' : 'Script disattivato!');
    });

    function updateStatusLabel(isActive) {
        if (isActive) {
            statusLabel.textContent = 'Script Attivo';
            statusLabel.style.color = 'var(--success-color)';
        } else {
            statusLabel.textContent = 'Script Disattivato';
            statusLabel.style.color = 'var(--text-light)';
        }
    }

    // --- SCHERMATA "PRENOTAZIONI IMPOSTATE" (scritte grandi) ---
    function mostraControllo() {
        const lista = document.getElementById('controllo-lista');
        const salvate = JSON.parse(localStorage.getItem('app_prenotazioni')) || [];
        lista.innerHTML = '';
        if (!salvate.length) {
            const v = document.createElement('p');
            v.className = 'controllo-vuoto';
            v.textContent = 'Nessuna prenotazione impostata';
            lista.appendChild(v);
            return;
        }
        // ordine: prima la prenotazione che parte per prima (dal giorno/ora attuali)
        const ora = new Date();
        const minDa = (r) => {
            const g = giorniSettimana.indexOf(r.pDay);
            const [h, m] = String(r.pTime).split(':').map(Number);
            const oggi = (ora.getDay() + 6) % 7; // 0 = Lunedi
            let d = ((g - oggi) * 1440) + (h * 60 + m) - (ora.getHours() * 60 + ora.getMinutes());
            if (d <= 0) d += 7 * 1440;
            return d;
        };
        salvate.map((r, i) => ({ r, i })).sort((a, b) => minDa(a.r) - minDa(b.r)).forEach(({ r, i }) => {
            const card = document.createElement('div');
            card.className = 'controllo-card';
            card.dataset.i = i;
            const titolo = document.createElement('div');
            titolo.className = 'c-corso';
            titolo.textContent = r.nome;
            card.appendChild(titolo);
            [['Il corso si svolge', `${r.day} dalle ${r.startTime} alle ${r.endTime}`],
             ['La prenotazione parte', `${r.pDay} alle ${r.pTime}`]].forEach(([et, tx]) => {
                const riga = document.createElement('div');
                riga.className = 'c-riga';
                const b = document.createElement('b');
                b.textContent = et;
                riga.appendChild(b);
                riga.appendChild(document.createTextNode(tx));
                card.appendChild(riga);
            });
            lista.appendChild(card);
        });
    }
    function aggiornaHome() {
        const salvate = JSON.parse(localStorage.getItem('app_prenotazioni')) || [];
        document.getElementById('home-vuoto').hidden = salvate.length > 0;
    }
    aggiornaHome();

    document.getElementById('btn-aggiorna-corsi').addEventListener('click', async () => {
        const esito = document.getElementById('verifica-esito');
        const lista = document.getElementById('verifica-lista');
        const btn = document.getElementById('btn-aggiorna-corsi');
        lista.innerHTML = '';
        esito.style.color = '#475569';
        esito.textContent = 'Aggiornamento in corso...';
        btn.disabled = true;
        const r = await window.Prenota.aggiornaCorsi();
        btn.disabled = false;
        if (!r.ok) { esito.style.color = '#b91c1c'; esito.textContent = r.errore; return; }
        ricostruisciCorsi();
        const salvate = JSON.parse(localStorage.getItem('app_prenotazioni')) || [];
        let problemi = 0;
        r.esiti.forEach((e, i) => {
            if (e.trovata || e.presente) return;
            problemi++;
            const x = salvate[i];
            const card = document.createElement('div');
            card.className = 'controllo-card';
            const t = document.createElement('div');
            t.className = 'c-stato no';
            t.textContent = `⚠ ${x.nome}: ${x.day} alle ${x.startTime} non trovata`;
            card.appendChild(t);
            if (e.alt.length) {
                const alt = document.createElement('div');
                alt.className = 'c-alt';
                alt.textContent = 'Lezioni di questo corso: ' + e.alt.join(', ');
                card.appendChild(alt);
            }
            lista.appendChild(card);
        });
        esito.style.color = problemi ? '#b91c1c' : '#15803d';
        esito.textContent = `Elenco corsi aggiornato (${r.corsi} corsi). ` + (problemi ? `${problemi} prenotazione/i da correggere:` : 'Prenotazioni in ordine.');
    });

    // --- LOGIN ---
    const formLogin = document.getElementById('form-login');
    const inputUsername = document.getElementById('username');
    const inputPassword = document.getElementById('password');
    const btnTogglePassword = document.getElementById('toggle-password');
    const inputToken = document.getElementById('appToken'); // assente: il token e' nel codice

    btnTogglePassword.addEventListener('click', () => {
        if (inputPassword.type === 'password') {
            inputPassword.type = 'text';
            btnTogglePassword.textContent = 'Nascondi';
        } else {
            inputPassword.type = 'password';
            btnTogglePassword.textContent = 'Mostra';
        }
    });

    const savedLogin = JSON.parse(localStorage.getItem('app_login')) || {};
    if (savedLogin.username) inputUsername.value = savedLogin.username;
    if (savedLogin.password) inputPassword.value = savedLogin.password;
    if (savedLogin.appToken && inputToken) inputToken.value = savedLogin.appToken;

    formLogin.addEventListener('submit', (e) => {
        e.preventDefault();
        localStorage.setItem('app_login', JSON.stringify({
            username: inputUsername.value.trim(),
            password: inputPassword.value,
            appToken: inputToken ? inputToken.value.replace(/\s+/g, '') : (savedLogin.appToken || '')
        }));
        showToast('Credenziali di login salvate!');
    });

    document.getElementById('btn-test').addEventListener('click', () => window.Prenota.test());

    // --- PRENOTAZIONI: corso + quando si svolge + quando parte la prenotazione ---
    const contenitore = document.getElementById('pren-container');
    const formPren = document.getElementById('form-pren');

    function etichetta(testo) {
        const p = document.createElement('p');
        p.className = 'pren-label';
        p.textContent = testo;
        return p;
    }

    function createPrenRow(d = {}) {
        const dati = {
            corso: d.corso || 0,
            day: d.day || '',
            startTime: d.startTime || '',
            endTime: d.endTime || '',
            pDay: d.pDay || '',
            pTime: d.pTime || ''
        };

        const row = document.createElement('div');
        row.className = 'pren-row';

        const top = document.createElement('div');
        top.className = 'pren-top';
        const corsoSelect = createCorsoSelect(dati.corso, d.nome);
        const del = document.createElement('button');
        del.type = 'button';
        del.className = 'btn-delete-slot';
        del.innerHTML = '🗑';
        del.addEventListener('click', () => row.remove());
        top.appendChild(corsoSelect);
        top.appendChild(del);

        // quando si svolge il corso
        const daySel = createDaySelect(dati.day);
        const startIn = document.createElement('input');
        startIn.type = 'time';
        startIn.value = dati.startTime;
        const endIn = document.createElement('input');
        endIn.type = 'time';
        endIn.value = dati.endTime;
        const range = document.createElement('div');
        range.className = 'time-range';
        range.appendChild(startIn);
        range.appendChild(document.createElement('span')).textContent = '-';
        range.appendChild(endIn);
        const lineaCorso = document.createElement('div');
        lineaCorso.className = 'pren-line';
        lineaCorso.appendChild(daySel);
        lineaCorso.appendChild(range);

        // quando parte la prenotazione
        const pDaySel = createDaySelect(dati.pDay);
        const pTimeIn = document.createElement('input');
        pTimeIn.type = 'time';
        pTimeIn.value = dati.pTime;
        const lineaPart = document.createElement('div');
        lineaPart.className = 'pren-line';
        lineaPart.appendChild(pDaySel);
        lineaPart.appendChild(pTimeIn);

        startIn.addEventListener('input', () => { endIn.value = addOneHour(startIn.value); });

        row.appendChild(top);
        row.appendChild(etichetta('Giorno e ora del corso'));
        row.appendChild(lineaCorso);
        row.appendChild(etichetta('Giorno e ora di partenza della prenotazione'));
        row.appendChild(lineaPart);
        contenitore.appendChild(row);
    }

    const salvate = JSON.parse(localStorage.getItem('app_prenotazioni')) || [];
    if (salvate.length) salvate.forEach(createPrenRow); else createPrenRow();

    document.getElementById('btn-add-pren').addEventListener('click', () => createPrenRow());

    formPren.addEventListener('submit', (e) => {
        e.preventDefault();
        const dati = Array.from(contenitore.querySelectorAll('.pren-row')).map(row => {
            const corsoSel = row.querySelector('.corso-select');
            const giorni = row.querySelectorAll('.pren-line select');
            const orari = row.querySelectorAll('.pren-line input[type="time"]');
            return {
                corso: Number(corsoSel.value),
                nome: corsoSel.options[corsoSel.selectedIndex].textContent,
                day: giorni[0].value,
                startTime: orari[0].value,
                endTime: orari[1].value,
                pDay: giorni[1].value,
                pTime: orari[2].value
            };
        });
        let primaIncompleta = null;
        contenitore.querySelectorAll('.pren-row').forEach((row, i) => {
            const x = dati[i];
            const manca = !x.day || !x.startTime || !x.endTime || !x.pDay || !x.pTime;
            row.classList.toggle('incompleta', manca);
            if (manca && !primaIncompleta) primaIncompleta = row;
        });
        if (primaIncompleta) {
            primaIncompleta.scrollIntoView({ block: 'center', behavior: 'smooth' });
            showToast('Imposta giorno e ora del corso e giorno e ora di partenza della prenotazione', true);
            return;
        }
        localStorage.setItem('app_prenotazioni', JSON.stringify(dati));
        aggiornaHome();
        showToast('Prenotazioni salvate!');
    });

    function spegniScript(motivo) {
        scriptStatusToggle.checked = false;
        localStorage.setItem('script_active', false);
        updateStatusLabel(false);
        showToast(motivo || 'Script fermato');
    }
    window.addEventListener('prenota-stop', (e) => {
        spegniScript((e && e.detail) || 'Script fermato');
        if (e && e.detail) aggiornaLicenza();
    });

    // --- ESITI (home) E LOG ---
    const nomeGiorno = (ms) => ['Domenica', 'Lunedì', 'Martedì', 'Mercoledì', 'Giovedì', 'Venerdì', 'Sabato'][new Date(ms).getDay()];
    const ggmm = (ms) => { const d = new Date(ms); return `${pad(d.getDate())}/${pad(d.getMonth() + 1)}`; };
    const hhmmss = (ms) => { const d = new Date(ms); return `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`; };

    async function mostraEsitiHome() {
        const ul = document.getElementById('home-esiti');
        // solo l'ULTIMO esito per ogni prenotazione (stesso corso, giorno, data e ora)
        const visti = new Set();
        const ultimi = [];
        (await window.Prenota.esiti()).slice().reverse().forEach(e => {
            const k = [e.corso, e.giorno, e.data || '', e.ora].join('|');
            if (visti.has(k)) return;
            visti.add(k);
            ultimi.push(e);
        });
        ul.innerHTML = '';
        ultimi.slice(0, 5).forEach(e => {
            const li = document.createElement('li');
            li.className = e.ok ? 'ok' : 'no';
            li.textContent = `Prenotazione per il corso ${e.corso} di ${e.giorno} alle ore ${e.ora} ${e.ok ? 'riuscita' : 'non riuscita'}`;
            ul.appendChild(li);
        });
    }

    async function mostraLog() {
        const lista = document.getElementById('log-lista');
        const tutti = (await window.Prenota.esiti()).slice().reverse();
        lista.innerHTML = '';
        if (!tutti.length) {
            const v = document.createElement('p');
            v.className = 'controllo-vuoto';
            v.textContent = 'Nessuna prenotazione effettuata finora';
            lista.appendChild(v);
            return;
        }
        const tab = document.createElement('table');
        tab.className = 'log-tabella';
        tab.innerHTML = '<thead><tr><th>Data e ora</th><th>Corso</th><th>Ora corso</th><th>Motivo</th></tr></thead>';
        const tb = document.createElement('tbody');
        tutti.forEach(e => {
            const tr = document.createElement('tr');
            tr.className = e.ok ? 'ok' : 'no';
            const celle = [
                `${nomeGiorno(e.t)} ${ggmm(e.t)} ${hhmmss(e.t)}`,
                e.corso,
                `${e.giorno}${e.data ? ' ' + e.data : ''} ${e.ora}`,
                (e.ok ? '✔ Riuscita' : '✖ Non riuscita') + (e.motivo ? ': ' + e.motivo : '')
            ];
            celle.forEach(tx => { const td = document.createElement('td'); td.textContent = tx; tr.appendChild(td); });
            tb.appendChild(tr);
        });
        tab.appendChild(tb);
        lista.appendChild(tab);
    }
    setInterval(() => {
        const attiva = document.querySelector('.view.active');
        if (!attiva) return;
        if (attiva.id === 'view-home') mostraEsitiHome();
        if (attiva.id === 'view-log') mostraLog();
    }, 5000);

    // --- LICENZA (codice dispositivo, seriale di attivazione, stato) ---
    const inputSeriale = document.getElementById('seriale-dispositivo');
    const inputAttiv = document.getElementById('attivazione');
    let codiceDispositivo = '';

    // Nessun messaggio se l'app e' attiva (niente "attiva", niente data di scadenza).
    // "App da attivare" = manca il codice di attivazione; "App non attiva" = scaduta o bloccata.
    function mostraAvvisoLicenza(r) {
        let titolo = '', testo = '';
        if (r && !r.ok) {
            if (r.stato === 'attesa' || r.stato === 'seriale') {
                titolo = 'App da attivare';
                testo = r.stato === 'seriale'
                    ? "Il codice di attivazione inserito non è valido. Controllalo oppure contatta il proprietario dell'app."
                    : "Vai su ATTIVAZIONE, copia il codice dispositivo e invialo al proprietario dell'app. Poi inserisci il codice di attivazione che ti darà.";
            } else if (r.stato === 'scaduta' || r.stato === 'bloccata') {
                titolo = 'App non attiva';
                testo = "Contatta il proprietario dell'app.";
            } else {
                titolo = 'Licenza non verificata';
                testo = r.msg || 'Controlla la connessione a internet.';
            }
        }
        document.querySelectorAll('[data-avviso]').forEach(p => {
            p.hidden = !titolo;
            p.innerHTML = '';
            if (titolo) {
                const t = document.createElement('strong'); t.textContent = titolo;
                const d = document.createElement('span'); d.textContent = testo;
                p.appendChild(t); p.appendChild(d);
            }
        });
    }

    async function aggiornaLicenza() {
        if (!codiceDispositivo) {
            codiceDispositivo = await window.Prenota.identita();
            inputSeriale.value = codiceDispositivo || "Disponibile solo nell'app Android";
        }
        const r = await window.Prenota.licenza();
        mostraAvvisoLicenza(r);
        return r;
    }

    inputAttiv.value = (JSON.parse(localStorage.getItem('app_licenza')) || {}).serial || '';
    document.getElementById('btn-attiva').addEventListener('click', async () => {
        localStorage.setItem('app_licenza', JSON.stringify({ serial: inputAttiv.value.trim() }));
        await aggiornaLicenza();
        showToast('Seriale salvato');
    });

    async function copiaTesto(t) {
        try { await navigator.clipboard.writeText(t); return true; } catch {}
        try { inputSeriale.select(); const ok = document.execCommand('copy'); inputSeriale.blur(); return ok; } catch { return false; }
    }
    document.getElementById('btn-copia-seriale').addEventListener('click', async () => {
        if (!codiceDispositivo) return showToast('Codice non disponibile');
        showToast((await copiaTesto(codiceDispositivo)) ? 'Codice copiato' : 'Copia non riuscita', false);
    });
    document.getElementById('btn-condividi-seriale').addEventListener('click', async () => {
        if (!codiceDispositivo) return showToast('Codice non disponibile');
        const testo = `Codice dispositivo Prenotazione Automatica: ${codiceDispositivo}`;
        if (navigator.share) { try { await navigator.share({ title: 'Codice dispositivo', text: testo }); return; } catch (e) { if (e && e.name === 'AbortError') return; } }
        showToast((await copiaTesto(testo)) ? 'Codice copiato' : 'Condivisione non disponibile');
    });

    // controllo all'apertura dell'app
    setTimeout(async () => { const r = await window.Prenota.licenza(); mostraAvvisoLicenza(r); }, 1500);
    mostraEsitiHome();

    // Toast Utility
    let toastTimer = null;
    function showToast(message, errore) {
        const toast = document.getElementById('toast');
        toast.textContent = message;
        toast.classList.toggle('errore', !!errore);
        toast.classList.add('show');
        clearTimeout(toastTimer);
        toastTimer = setTimeout(() => toast.classList.remove('show'), errore ? 4500 : 2500);
    }
});
