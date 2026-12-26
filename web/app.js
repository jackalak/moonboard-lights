/*
 * Board Lights, browser version: the page.
 * The start screen, the list of problems, a problem on its board, setting your own, and the
 * Bluetooth dialog. The boards and the light message are in core.js, the link in ble.js.
 */
(function () {
    'use strict';

    var Core = self.BLCore, Ble = self.BLBle;
    /** The Android app's own files: problem lists, hold sets, pictures. */
    var ASSETS = '../assets/';
    var LINKS = {
        youtube: 'https://www.youtube.com/@RealWorldClimbing',
        app: 'https://github.com/jackalak/moonboard-lights',
        pi: 'https://github.com/jackalak/moonboard-pi',
        play: 'https://play.google.com/store/apps/details?id=com.trainingboard.moon',
        appStore: 'https://apps.apple.com/app/id6446842142',
        community: 'https://www.moonboard.com/',
        shop: 'https://moonclimbing.com/'
    };
    var NOT_MOONBOARD = 'This app is free fan material inspired by MoonBoard. It is not affiliated with, or approved by, MoonBoard or Moon Climbing.';
    /** Height of a row of the list, px (app.css has the same). */
    var ROW = 60;
    /** Space left of the board for the row numbers, in holds. */
    var LABEL = 1;

    // ------------------------------------------------------------------ what is remembered

    function load(name, fallback) {
        try {
            var v = localStorage.getItem(name);
            return v ? JSON.parse(v) : fallback;
        } catch (e) {
            return fallback;
        }
    }

    function store(name, value) {
        try {
            localStorage.setItem(name, JSON.stringify(value));
        } catch (e) {
            toast('Could not save: the browser\'s storage is full or switched off');
        }
    }

    var DEFAULTS = {
        setup: '2016', angle: 40, sort: 'repeats', min: -1, max: Core.FONT.length - 1, bench: false, fav: false,
        mine: false, hideSent: false, minRepeats: 0, text: '', autoLight: true, lightAbove: false, off: {}
    };
    var S = load('bl.settings', {});
    for (var d in DEFAULTS) if (S[d] === undefined) S[d] = DEFAULTS[d];
    if (!Core.setup(S.setup)) S.setup = '2016';
    /** Favourites and sends, by Core.key(): {fav: {key: true}, sends: {key: ['2026-12-25', ...]}}. */
    var LOG = load('bl.log', {fav: {}, sends: {}});
    /** Problems set here: [{id, setup, name, grade, angle, start, moves, end, date, modified}]. */
    var MINE = load('bl.mine', []);

    function saveSettings() {
        store('bl.settings', S);
    }

    // ------------------------------------------------------------------------- small tools

    function $(id) {
        return document.getElementById(id);
    }

    function el(tag, props, kids) {
        var e = document.createElement(tag);
        for (var k in props || {}) {
            var v = props[k];
            if (v === undefined || v === null || v === false) continue;
            if (k === 'class') e.className = v;
            else if (k === 'text') e.textContent = v;
            else if (k.substring(0, 2) === 'on') e.addEventListener(k.substring(2), v);
            else e.setAttribute(k, v === true ? '' : v);
        }
        (kids || []).forEach(function (c) {
            if (c) e.appendChild(typeof c === 'string' ? document.createTextNode(c) : c);
        });
        return e;
    }

    function esc(s) {
        return String(s).replace(/[&<>"']/g, function (c) {
            return {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', '\'': '&#39;'}[c];
        });
    }

    function count(n) {
        return Number(n).toLocaleString('en-US');
    }

    function today() {
        var t = new Date();
        return t.getFullYear() + '-' + ('0' + (t.getMonth() + 1)).slice(-2) + '-' + ('0' + t.getDate()).slice(-2);
    }

    var toastTimer = 0;

    function toast(text) {
        var t = $('toast');
        if (!t) return;
        t.textContent = text;
        t.classList.add('on');
        clearTimeout(toastTimer);
        toastTimer = setTimeout(function () { t.classList.remove('on'); }, 3200);
    }

    function closeModal() {
        $('modal').hidden = true;
        $('modalBody').textContent = '';
    }

    function openModal(title, kids) {
        $('modalTitle').textContent = title;
        var body = $('modalBody');
        body.textContent = '';
        kids.forEach(function (k) { if (k) body.appendChild(k); });
        $('modal').hidden = false;
        body.scrollTop = 0;
    }

    function check(label, on, changed) {
        var box = el('input', {type: 'checkbox'});
        box.checked = !!on;
        box.addEventListener('change', function () { changed(box.checked); });
        return el('label', {class: 'check'}, [box, el('span', {text: label})]);
    }

    function picker(options, value, changed) {
        var s = el('select', {class: 'pick'});
        options.forEach(function (o) {
            var op = el('option', {value: String(o[0]), text: o[1]});
            if (String(o[0]) === String(value)) op.selected = true;
            s.appendChild(op);
        });
        s.addEventListener('change', function () { changed(s.value); });
        return s;
    }

    function button(text, cls, tap) {
        return el('button', {class: cls || 'btn', type: 'button', text: text, onclick: tap});
    }

    // ------------------------------------------------------------------------ the boards

    var boards = {}, loading = {};

    /** A file of the app as text; the problem lists are gzip files, unpacked here. */
    function fetchText(url) {
        return fetch(url).then(null, function () {
            throw new Error('No connection, and this board has not been opened on this device before');
        }).then(function (r) {
            if (!r.ok) throw new Error('Could not load ' + url.replace(ASSETS, '') + ' (' + r.status + ')');
            return r.arrayBuffer();
        }).then(function (buf) {
            var b = new Uint8Array(buf);
            if (b.length > 2 && b[0] === 0x1f && b[1] === 0x8b) {
                if (typeof DecompressionStream === 'undefined') {
                    throw new Error('This browser is too old to unpack the problem lists: it takes iOS 16.4 or a current Chrome, Edge or Firefox');
                }
                return new Response(new Blob([b]).stream().pipeThrough(new DecompressionStream('gzip'))).text();
            }
            return new TextDecoder('utf-8').decode(b);
        });
    }

    function loadBoard(key) {
        if (boards[key]) return Promise.resolve(boards[key]);
        if (!loading[key]) {
            loading[key] = Promise.all([
                fetchText(ASSETS + 'problems_' + key + '.tsv.gz'),
                fetchText(ASSETS + 'holdsets_' + key + '.txt').catch(function () { return ''; })
            ]).then(function (r) {
                var b = {key: key, problems: Core.parseProblems(r[0]), sets: r[1] ? Core.parseHoldSets(r[1]) : null};
                b.angles = Core.angles(b.problems);
                boards[key] = b;
                delete loading[key];
                return b;
            }, function (e) {
                delete loading[key];
                throw e;
            });
        }
        return loading[key];
    }

    function offSets() {
        return S.off[S.setup] || {};
    }

    function mineFor(key) {
        var out = [];
        MINE.forEach(function (m) {
            if (m.setup !== key) return;
            out.push({
                id: m.id, name: m.name, grade: m.grade, setter: 'Set here', repeats: 0, bench: false, angle: m.angle,
                start: m.start, moves: m.moves, end: m.end, date: m.date || '', stars: 0, step: Core.step(m.grade), mine: true
            });
        });
        return out;
    }

    // -------------------------------------------------------------------------- the list

    var shown = [];          // the problems listed, in order
    var current = null;      // the problem on the board
    var drawn = {first: -1, last: -1};

    function sentCount(p) {
        var s = LOG.sends[Core.key(p, S.setup)];
        return s ? s.length : 0;
    }

    function isFav(p) {
        return !!LOG.fav[Core.key(p, S.setup)];
    }

    function wants() {
        return {angle: S.angle, min: S.min, max: S.max, bench: S.bench, fav: S.fav, mine: S.mine, hideSent: S.hideSent,
            minRepeats: S.minRepeats, text: S.text, sort: S.sort};
    }

    /** How many of the filters are set, for the Filter button. */
    function filtersOn() {
        var n = 0;
        if (S.min > -1 || S.max < Core.FONT.length - 1) n++;
        ['bench', 'fav', 'mine', 'hideSent'].forEach(function (k) { if (S[k]) n++; });
        if (S.minRepeats) n++;
        for (var k in offSets()) if (offSets()[k]) { n++; break; }
        return n;
    }

    /** Works the list out again. A change of filter takes a problem that is no longer listed off the board. */
    function refresh() {
        var b = boards[S.setup];
        if (!b) return;
        shown = Core.choose(b.problems.concat(mineFor(S.setup)), wants(),
            {setup: S.setup, sets: b.sets, off: offSets(), fav: LOG.fav, sends: LOG.sends});
        if (current) {
            var k = Core.key(current, S.setup), at = -1;
            for (var i = 0; i < shown.length && at < 0; i++) {
                if (shown[i] === current || (shown[i].mine && current.mine && shown[i].id === current.id)
                        || (!shown[i].mine && !current.mine && shown[i].name === current.name && Core.key(shown[i], S.setup) === k)) at = i;
            }
            if (at < 0) closeProblem();
            else current = shown[at];
        }
        $('count').textContent = count(shown.length) + (shown.length === 1 ? ' problem' : ' problems');
        var n = filtersOn();
        $('filterBtn').textContent = n ? 'Filter \u00B7 ' + n : 'Filter';
        $('filterBtn').classList.toggle('set', n > 0);
        $('empty').hidden = shown.length > 0;
        drawList(true);
        paintProblem();
    }

    function rowHtml(i) {
        var p = shown[i], tags = '';
        if (p.bench) tags += '<span class="tag b">B</span>';
        if (p.mine) tags += '<span class="tag m">mine</span>';
        if (isFav(p)) tags += '<span class="tag f">\u2605</span>';
        var sent = sentCount(p);
        if (sent) tags += '<span class="tag s">\u2713' + (sent > 1 ? sent : '') + '</span>';
        var sub = p.mine ? 'Set here' + (p.date ? ' \u00B7 ' + esc(p.date) : '')
            : esc(p.setter) + ' \u00B7 ' + count(p.repeats) + (p.repeats === 1 ? ' repeat' : ' repeats')
            + (p.stars > 0 ? ' \u00B7 ' + Core.stars(p.stars) : '');
        return '<div class="row' + (p === current ? ' cur' : '') + '" data-i="' + i + '">'
            + '<div class="rmain"><div class="rname">' + esc(p.name) + tags + '</div><div class="rsub">' + sub + '</div></div>'
            + '<div class="rgrade">' + esc(p.step >= -1 ? Core.gradeName(p.step) : p.grade) + '<small>' + esc(p.step >= 0 ? Core.V[p.step] : p.step === -1 ? 'V0' : '') + '</small></div></div>';
    }

    /** Only the rows in view (and a few either side) exist: a board has up to 98,000 problems. */
    function drawList(force) {
        var box = $('list'), n = shown.length;
        $('spacer').style.height = (n * ROW) + 'px';
        var first = Math.max(0, Math.floor(box.scrollTop / ROW) - 8);
        var last = Math.min(n, Math.ceil((box.scrollTop + box.clientHeight) / ROW) + 8);
        if (!force && first === drawn.first && last === drawn.last) return;
        drawn = {first: first, last: last};
        var html = '';
        for (var i = first; i < last; i++) html += rowHtml(i);
        var rows = $('rows');
        rows.style.transform = 'translateY(' + (first * ROW) + 'px)';
        rows.innerHTML = html;
    }

    function scrollToCurrent() {
        var i = shown.indexOf(current);
        if (i < 0) return;
        var box = $('list'), top = i * ROW;
        if (top < box.scrollTop) box.scrollTop = top;
        else if (top + ROW > box.scrollTop + box.clientHeight) box.scrollTop = top + ROW - box.clientHeight;
    }

    // ------------------------------------------------------------------------ the problem

    var editing = null;      // a problem being set: {id, name, grade, angle, roles: {hold: 0 start, 1 hold, 2 finish}}
    var pushed = false;      // the problem screen is a step in the browser's history (narrow screens)

    function narrow() {
        return !window.matchMedia('(min-width: 860px) and (orientation: landscape)').matches;
    }

    function show(i) {
        if (i < 0 || i >= shown.length) return;
        editing = null;
        current = shown[i];
        var main = $('main');
        main.classList.remove('editing');
        if (!main.classList.contains('show-problem')) {
            main.classList.add('show-problem');
            if (narrow() && !pushed) {
                history.pushState({problem: true}, '');
                pushed = true;
            }
        }
        paintProblem();
        drawList(true);
        scrollToCurrent();
        if (S.autoLight && Ble.state.connected) light(true);
    }

    function closeProblem() {
        current = null;
        editing = null;
        $('main').classList.remove('show-problem', 'editing');
        paintProblem();
        drawList(true);
    }

    function back() {
        if (pushed) history.back();
        else closeProblem();
    }

    function step(by) {
        if (editing) return;
        var i = shown.indexOf(current);
        if (i < 0) i = by > 0 ? -1 : shown.length;
        show(Math.max(0, Math.min(shown.length - 1, i + by)));
    }

    function light(quiet) {
        if (!Ble.state.connected) {
            if (!quiet) bluetoothDialog();
            return;
        }
        var p = editing ? editingProblem() : current;
        if (p) Ble.send(Core.ledMessage(p, S.setup, S.lightAbove));
    }

    function lightsOff() {
        if (Ble.state.connected) Ble.send(Core.LIGHTS_OFF);
    }

    function paintProblem() {
        var p = current, main = $('main');
        main.classList.toggle('editing', !!editing);
        $('nothing').hidden = !!(p || editing);
        $('problemBody').hidden = !(p || editing);
        if (editing) {
            $('title').textContent = editing.id ? 'Edit your problem' : 'New problem';
            $('info').textContent = 'Tap a hold: blue hold, tap again for a green start, again for a red finish, again to take it off.';
        } else if (p) {
            $('title').textContent = p.name;
            var bits = [Core.gradeLabel(p.grade)];
            if (p.angle) bits.push(p.angle + '\u00B0');
            if (p.mine) bits.push('set here');
            else {
                bits.push(p.setter);
                bits.push(count(p.repeats) + (p.repeats === 1 ? ' repeat' : ' repeats'));
                if (p.stars > 0) bits.push(Core.stars(p.stars));
                if (p.bench) bits.push('benchmark');
            }
            $('info').textContent = bits.join(' \u00B7 ');
            var fav = isFav(p), sent = sentCount(p);
            setAct('favBtn', fav ? '\u2605' : '\u2606', 'Favourite', fav);
            setAct('sentBtn', '\u2713', sent ? 'Sent' + (sent > 1 ? ' \u00D7' + sent : '') : 'Log a send', sent > 0);
            $('editBtn').hidden = !p.mine;
        }
        paintBluetooth();
        drawBoard();
    }

    function setAct(id, icon, label, on) {
        var b = $(id);
        b.firstChild.textContent = icon;
        b.lastChild.textContent = label;
        b.classList.toggle('set', !!on);
    }

    function toggleFav() {
        if (!current) return;
        var k = Core.key(current, S.setup);
        if (LOG.fav[k]) delete LOG.fav[k];
        else LOG.fav[k] = true;
        store('bl.log', LOG);
        if (S.fav) refresh();
        else {
            paintProblem();
            drawList(true);
        }
    }

    function logSend() {
        if (!current) return;
        var k = Core.key(current, S.setup), sends = LOG.sends[k] || [];
        function done() {
            if (sends.length) LOG.sends[k] = sends;
            else delete LOG.sends[k];
            store('bl.log', LOG);
            closeModal();
            if (S.hideSent) refresh();
            else {
                paintProblem();
                drawList(true);
            }
        }
        if (!sends.length) {
            sends.push(today());
            toast('Sent! Logged for today.');
            done();
            return;
        }
        openModal('Sent ' + (sends.length === 1 ? 'once' : sends.length + ' times'), [
            el('p', {text: 'Logged on ' + sends.join(', ') + '.'}),
            button('Log another send today', 'btn primary', function () { sends.push(today()); done(); }),
            button('Take the last one off', 'btn', function () { sends.pop(); done(); })
        ]);
    }

    // -------------------------------------------------------------------------- the board

    var images = {};
    var geo = null;          // where the board was last drawn: {cell, ox, oy, rows}

    function image(name) {
        var e = images[name];
        if (!e) {
            e = images[name] = {im: new Image(), ok: false};
            e.im.onload = function () {
                e.ok = true;
                drawBoard();
            };
            e.im.src = ASSETS + name;
        }
        return e.ok ? e.im : null;
    }

    var COLOUR = ['#00C846', '#2878FF', '#EB2828'];     // start, hold, finish: as the LED box lights them

    function ring(g, x, y, cell, colour) {
        var r = cell * 0.42;
        g.beginPath();
        g.arc(x, y, r, 0, Math.PI * 2);
        g.globalAlpha = 0.25;
        g.fillStyle = colour;
        g.fill();
        g.globalAlpha = 0.9;
        g.lineWidth = cell * 0.24;         // a dark edge, so the ring shows on any hold and on the red logo
        g.strokeStyle = '#000';
        g.stroke();
        g.globalAlpha = 1;
        g.lineWidth = cell * 0.12;
        g.strokeStyle = colour;
        g.stroke();
    }

    function drawBoard() {
        var cv = $('board');
        if (!cv) return;
        var wrap = cv.parentNode, w = wrap.clientWidth, h = wrap.clientHeight;
        if (!w || !h || !(current || editing)) return;
        var dpr = window.devicePixelRatio || 1;
        if (cv.width !== Math.round(w * dpr) || cv.height !== Math.round(h * dpr)) {
            cv.width = Math.round(w * dpr);
            cv.height = Math.round(h * dpr);
            cv.style.width = w + 'px';
            cv.style.height = h + 'px';
        }
        var g = cv.getContext('2d');
        g.setTransform(dpr, 0, 0, dpr, 0, 0);
        g.clearRect(0, 0, w, h);

        var key = S.setup, rows = Core.rows(key), b = boards[key];
        var wide = LABEL + Core.COLS + 0.2, high = rows + 1.2;
        // A clear strip stays at both sides, and a narrow one above and below: never right up against the edge.
        var side = Math.min(Math.max(8, w * 0.02), w * 0.03), end = Math.min(4, h * 0.015);
        var cell = Math.min((w - 2 * side) / wide, (h - 2 * end) / high);
        var ox = (w - cell * wide) / 2, oy = (h - cell * high) / 2;
        geo = {cell: cell, ox: ox, oy: oy, rows: rows};
        var left = ox + cell * LABEL;

        // The panel, in the colour of the wood, until its picture is there.
        g.fillStyle = 'rgb(221,194,148)';
        g.beginPath();
        var px = left - cell * 0.1, pw = cell * (Core.COLS + 0.2), ph = cell * (rows + 0.6), pr = cell * 0.25;
        g.moveTo(px + pr, oy);
        g.arcTo(px + pw, oy, px + pw, oy + ph, pr);
        g.arcTo(px + pw, oy + ph, px, oy + ph, pr);
        g.arcTo(px, oy + ph, px, oy, pr);
        g.arcTo(px, oy, px + pw, oy, pr);
        g.fill();

        // The plywood over all of it. The low boards take the upper sheets; the two boards that hang
        // on the right of our own wall have it turned over, as in the Android app.
        g.imageSmoothingQuality = 'high';
        var wood = image('wood.webp'), logo = image('wood_logo.webp');
        if (wood) {
            g.save();
            g.clip();
            if (key === '2017' || key === '2019') {
                g.translate(2 * px + pw, 0);
                g.scale(-1, 1);
            }
            g.drawImage(wood, 0, 0, wood.naturalWidth, wood.naturalHeight * rows / 18, px, oy, pw, ph);
            g.restore();
        }
        if (logo) {
            var lh = cell * rows * 10 / 18, lw = lh * logo.naturalWidth / logo.naturalHeight;
            g.drawImage(logo, left + (cell * Core.COLS - lw) / 2, oy + cell * rows * 0.47 - lh / 2, lw, lh);
        }
        // A dot where a bolt hole has no hold, and on it a picture of each hold set (each has half a hold of margin).
        var off = offSets();
        g.fillStyle = 'rgb(64,46,30)';
        for (var c = 0; c < Core.COLS; c++) {
            for (var r = 1; r <= rows; r++) {
                var its = b && b.sets.setOf[String.fromCharCode(65 + c) + r];
                if (its && !off[its]) continue;
                g.beginPath();
                g.arc(left + cell * (c + 0.5), oy + cell * (rows - r + 0.5), cell * 0.07, 0, Math.PI * 2);
                g.fill();
            }
        }
        if (b) {
            Core.setPictures(key, b.sets, off).forEach(function (name) {
                var im = image(name);
                if (im) g.drawImage(im, left - cell * 0.5, oy - cell * 0.5, cell * (Core.COLS + 1), cell * (rows + 1));
            });
        }

        g.fillStyle = '#c3ccd6';
        g.font = (cell * 0.42) + 'px system-ui, -apple-system, "Segoe UI", Roboto, sans-serif';
        g.textAlign = 'center';
        g.textBaseline = 'middle';
        for (var c2 = 0; c2 < Core.COLS; c2++) {
            g.fillText(String.fromCharCode(65 + c2), left + cell * (c2 + 0.5), oy + cell * (rows + 0.92));
        }
        for (var r2 = 1; r2 <= rows; r2++) g.fillText(String(r2), ox + cell * LABEL / 2, oy + cell * (rows - r2 + 0.5));

        function at(hold, role) {
            if (Core.row(hold) > rows) return;
            ring(g, left + cell * (Core.col(hold) + 0.5), oy + cell * (rows - Core.row(hold) + 0.5), cell, COLOUR[role]);
        }
        if (editing) {
            for (var hold in editing.roles) at(hold, editing.roles[hold]);
        } else {
            var hs = Core.holdsOf(current);
            hs.start.forEach(function (x) { at(x, 0); });
            hs.moves.forEach(function (x) { at(x, 1); });
            hs.end.forEach(function (x) { at(x, 2); });
        }
    }

    // ------------------------------------------------------------------- setting your own

    function editingProblem() {
        var lists = [[], [], []];
        for (var h in editing.roles) lists[editing.roles[h]].push(h);
        return {name: editing.name, grade: editing.grade, angle: editing.angle,
            start: lists[0].join(','), moves: lists[1].join(','), end: lists[2].join(',')};
    }

    function startEdit(p) {
        var b = boards[S.setup];
        if (!b) return;
        editing = {id: p ? p.id : null, name: p ? p.name : '', grade: p ? p.grade : '6B+',
            angle: p ? p.angle : (S.angle || b.angles[b.angles.length - 1] || 40), roles: {}};
        if (p) {
            var h = Core.holdsOf(p);
            h.start.forEach(function (x) { editing.roles[x] = 0; });
            h.moves.forEach(function (x) { editing.roles[x] = 1; });
            h.end.forEach(function (x) { editing.roles[x] = 2; });
        }
        $('editName').value = editing.name;
        var grades = [['5', '5 / V0']].concat(Core.FONT.map(function (f, i) { return [f, f + ' / ' + Core.V[i]]; }));
        var gs = $('editGrade');
        gs.textContent = '';
        grades.forEach(function (o) {
            var op = el('option', {value: o[0], text: o[1]});
            if (o[0] === editing.grade) op.selected = true;
            gs.appendChild(op);
        });
        var as = $('editAngle');
        as.textContent = '';
        (b.angles.length ? b.angles : [40]).forEach(function (a) {
            var op = el('option', {value: String(a), text: a + '\u00B0'});
            if (a === editing.angle) op.selected = true;
            as.appendChild(op);
        });
        $('deleteBtn').hidden = !editing.id;
        var main = $('main');
        if (!main.classList.contains('show-problem')) {
            main.classList.add('show-problem');
            if (narrow() && !pushed) {
                history.pushState({problem: true}, '');
                pushed = true;
            }
        }
        paintProblem();
    }

    /** A tap on the board while setting: hold, start, finish, off. Two starts and two finishes at most. */
    function tapBoard(ev) {
        if (!editing || !geo) return;
        var box = $('board').getBoundingClientRect();
        var c = Math.floor((ev.clientX - box.left - geo.ox) / geo.cell - LABEL);
        var r = geo.rows - Math.floor((ev.clientY - box.top - geo.oy) / geo.cell);
        if (c < 0 || c >= Core.COLS || r < 1 || r > geo.rows) return;
        var hold = Core.holdName(c, r), b = boards[S.setup];
        if (b && b.sets) {
            var set = b.sets.setOf[hold];
            if (!set || offSets()[set]) {
                toast(set ? 'That hold\'s set (' + set + ') is not on the wall' : 'No hold there on this board');
                return;
            }
        }
        var counts = [0, 0, 0];
        for (var h in editing.roles) if (h !== hold) counts[editing.roles[h]]++;
        var order = [1, 0, 2, -1], now = editing.roles[hold], at = now === undefined ? -1 : order.indexOf(now);
        var next = order[at + 1];
        while (next !== -1 && next !== 1 && counts[next] >= 2) next = order[order.indexOf(next) + 1];
        if (next === -1) delete editing.roles[hold];
        else editing.roles[hold] = next;
        drawBoard();
        if (S.autoLight && Ble.state.connected) light(true);
    }

    function saveEdit() {
        var p = editingProblem();
        if (!p.start || !p.end) {
            toast('It takes a green start hold and a red finish hold');
            return;
        }
        var name = $('editName').value.trim();
        if (!name) {
            var n = 1;
            MINE.forEach(function (m) { if (m.setup === S.setup) n++; });
            name = 'My problem ' + n;
        }
        var rec = {id: editing.id || ('w' + Date.now().toString(36) + Math.floor(Math.random() * 1e6).toString(36)),
            setup: S.setup, name: name, grade: $('editGrade').value, angle: parseInt($('editAngle').value, 10) || 40,
            start: p.start, moves: p.moves, end: p.end, date: today(), modified: Date.now()};
        var at = -1;
        MINE.forEach(function (m, i) { if (m.id === rec.id) at = i; });
        if (at >= 0) {
            rec.date = MINE[at].date || rec.date;
            MINE[at] = rec;
        } else MINE.push(rec);
        store('bl.mine', MINE);
        editing = null;
        current = {id: rec.id, mine: true, name: rec.name, angle: rec.angle, start: rec.start, moves: rec.moves, end: rec.end};
        if (S.angle !== rec.angle) {
            S.angle = rec.angle;
            saveSettings();
            paintBar();
        }
        refresh();
        if (!current) toast('Saved. It is not in the list with the filters as they are.');
        else {
            toast('Saved');
            scrollToCurrent();
        }
    }

    function cancelEdit() {
        editing = null;
        if (current) paintProblem();        // back to the problem that was on the board
        else if (pushed) history.back();
        else closeProblem();
    }

    function deleteEdit() {
        var id = editing && editing.id;
        if (!id) return;
        openModal('Delete this problem?', [
            el('p', {text: '"' + editing.name + '" is taken off this device. It cannot be brought back.'}),
            button('Delete it', 'btn danger', function () {
                MINE = MINE.filter(function (m) { return m.id !== id; });
                store('bl.mine', MINE);
                closeModal();
                editing = null;
                current = null;
                if (pushed) history.back();
                else closeProblem();
                refresh();
            }),
            button('Keep it', 'btn', closeModal)
        ]);
    }

    // --------------------------------------------------------------------------- dialogs

    function boardDialog() {
        var kids = Core.SETUPS.map(function (s) {
            return button(s.name, 'btn choice' + (s.key === S.setup ? ' primary' : ''), function () {
                closeModal();
                openBoard(s.key);
            });
        });
        kids.push(el('p', {class: 'note', text: 'Each board has its own problems. A board\'s list is fetched the first time you open it and then kept on this device.'}));
        openModal('Which board?', kids);
    }

    function filterDialog() {
        var b = boards[S.setup];
        var grades = [[-1, '5']].concat(Core.FONT.map(function (f, i) { return [i, f + ' / ' + Core.V[i]]; }));
        function again() {
            saveSettings();
            refresh();
        }
        var kids = [
            el('div', {class: 'line'}, [el('span', {text: 'Grade from'}), picker(grades, S.min, function (v) {
                S.min = parseInt(v, 10);
                if (S.max < S.min) S.max = S.min;
                again();
                filterDialog();
            }), el('span', {text: 'to'}), picker(grades, S.max, function (v) {
                S.max = parseInt(v, 10);
                if (S.min > S.max) S.min = S.max;
                again();
                filterDialog();
            })]),
            check('Benchmarks only', S.bench, function (v) { S.bench = v; again(); }),
            check('Favourites only', S.fav, function (v) { S.fav = v; again(); }),
            check('Problems set here only', S.mine, function (v) { S.mine = v; again(); }),
            check('Hide the ones I have sent', S.hideSent, function (v) { S.hideSent = v; again(); }),
            el('div', {class: 'line'}, [el('span', {text: 'Repeats at least'}), picker(
                [[0, 'any'], [10, '10'], [100, '100'], [1000, '1,000'], [10000, '10,000']], S.minRepeats,
                function (v) { S.minRepeats = parseInt(v, 10); again(); })])
        ];
        if (b && b.sets && b.sets.names.length > 1) {
            kids.push(el('h3', {text: 'Hold sets on the wall'}));
            b.sets.names.forEach(function (name) {
                kids.push(check(name, !offSets()[name], function (v) {
                    var off = S.off[S.setup] || (S.off[S.setup] = {});
                    if (v) delete off[name];
                    else off[name] = true;
                    again();
                }));
            });
            kids.push(el('p', {class: 'note', text: 'A problem that needs a hold of a set you have taken off is left out of the list.'}));
        }
        kids.push(button('Clear every filter', 'btn', function () {
            ['min', 'max', 'bench', 'fav', 'mine', 'hideSent', 'minRepeats'].forEach(function (k) { S[k] = DEFAULTS[k]; });
            delete S.off[S.setup];
            again();
            filterDialog();
        }));
        kids.push(button('Done', 'btn primary', closeModal));
        openModal('Filter', kids);
    }

    function sortDialog() {
        openModal('Sort', Core.SORTS.map(function (s) {
            return button(s.name, 'btn choice' + (s.key === S.sort ? ' primary' : ''), function () {
                S.sort = s.key;
                saveSettings();
                closeModal();
                $('list').scrollTop = 0;
                refresh();
                paintBar();
            });
        }));
    }

    function bluetoothDialog() {
        var st = Ble.state, kids = [];
        function again() {
            if (!$('modal').hidden) bluetoothDialog();
        }
        if (st.kind === 'none') {
            kids.push(el('p', {text: 'This browser has no Bluetooth, so here the app shows the problems without lighting the wall.'}));
            kids.push(el('p', {text: 'The lights work in Chrome or Edge on a computer or an Android phone, and with the desktop program that comes with Board Lights. Safari and Firefox have no Bluetooth for web pages, on an iPhone or anywhere else.'}));
            if (st.why) kids.push(el('p', {class: 'note', text: 'The desktop program says: ' + st.why}));
        } else if (st.connected) {
            kids.push(el('p', {text: 'Connected to ' + st.name + '.'}));
            kids.push(button('Light this problem', 'btn primary', function () { light(true); closeModal(); }));
            kids.push(button('Lights off', 'btn', lightsOff));
            kids.push(button('Disconnect', 'btn', function () { Ble.disconnect().then(again); }));
        } else if (st.kind === 'web') {
            kids.push(el('p', {text: 'Switch the LED box on, then pick it from the browser\'s list. It is called MoonBoard A, MoonBoard B or similar.'}));
            var pick = function (every) {
                return function () {
                    Ble.pickWeb(every).then(function () {
                        toast('Connected to ' + Ble.state.name);
                        closeModal();
                        if (S.autoLight) light(true);
                    }, function (e) {
                        var m = String((e && e.message) || e);
                        if (e && e.name === 'NotFoundError') return;      // the list was closed without a choice
                        if (/globally disabled|not supported|adapter not available/i.test(m)) {
                            m += '. On Linux, Chrome keeps Bluetooth for web pages behind a switch: open chrome://flags, turn on "Experimental Web Platform features" and restart it. Or use the desktop program, which needs no switch.';
                        }
                        Ble.state.note = m;
                        again();
                    });
                };
            };
            kids.push(button('Connect to an LED box', 'btn primary', pick(false)));
            kids.push(button('Not in the list? Show every Bluetooth device', 'btn', pick(true)));
        } else {
            kids.push(el('p', {text: 'The desktop program does the Bluetooth (' + st.bridge + '). Switch the LED box on, then look for it.'}));
            var found = el('div', {class: 'found'});
            var look = function (every) {
                return function () {
                    found.textContent = 'Looking for LED boxes, about 6 seconds \u2026';
                    Ble.scan(every).then(function (devs) {
                        found.textContent = '';
                        if (!devs.length) {
                            found.textContent = every ? 'No Bluetooth device answered.' : 'No LED box answered. Is it switched on and near?';
                            return;
                        }
                        devs.forEach(function (dv) {
                            found.appendChild(button(dv.name + (dv.signal ? '  \u00B7  signal ' + dv.signal + ' dBm' : ''), 'btn choice', function () {
                                found.textContent = 'Connecting to ' + dv.name + ' \u2026';
                                Ble.connectBridge(dv.id, dv.name).then(function () {
                                    toast('Connected to ' + Ble.state.name);
                                    closeModal();
                                    if (S.autoLight) light(true);
                                }, function (e) {
                                    found.textContent = String((e && e.message) || e);
                                });
                            }));
                        });
                    }, function (e) {
                        found.textContent = String((e && e.message) || e);
                    });
                };
            };
            kids.push(button('Look for LED boxes', 'btn primary', look(false)));
            kids.push(button('Show every Bluetooth device', 'btn', look(true)));
            kids.push(found);
        }
        if (st.note) kids.push(el('p', {class: 'note warn', text: st.note}));
        if (st.kind !== 'none') {
            kids.push(el('h3', {text: 'Lighting'}));
            kids.push(check('Light each problem as I open it', S.autoLight, function (v) { S.autoLight = v; saveSettings(); }));
            kids.push(check('Also light the LED above each hold (newer official LED boxes)', S.lightAbove, function (v) {
                S.lightAbove = v;
                saveSettings();
                if (Ble.state.connected) light(true);
            }));
            kids.push(el('p', {class: 'note', text: 'Green is a start hold, blue a hold, red a finish hold, as in MoonBoard\'s own app.'}));
        }
        openModal('Bluetooth', kids);
    }

    function backupText() {
        return JSON.stringify({app: 'Board Lights browser version', version: 1, saved: new Date().toISOString(),
            log: LOG, mine: MINE}, null, 1);
    }

    function backupNow() {
        var url = URL.createObjectURL(new Blob([backupText()], {type: 'application/json'}));
        var a = el('a', {href: url, download: 'board-lights-' + today() + '.json'});
        document.body.appendChild(a);
        a.click();
        setTimeout(function () {
            document.body.removeChild(a);
            URL.revokeObjectURL(url);
        }, 1000);
    }

    /** Adds a backup to what is here: favourites and sends are joined, a problem set here is replaced only by a newer copy. */
    function restoreFrom(text) {
        var data;
        try {
            data = JSON.parse(text);
        } catch (e) {
            data = null;
        }
        if (!data || data.version !== 1 || !data.log || !Array.isArray(data.mine)) {
            toast('That is not a Board Lights backup file');
            return;
        }
        var added = {fav: 0, sends: 0, mine: 0};
        for (var k in data.log.fav || {}) if (!LOG.fav[k]) { LOG.fav[k] = true; added.fav++; }
        for (var s in data.log.sends || {}) {
            var have = LOG.sends[s] || [], got = data.log.sends[s];
            if (!Array.isArray(got)) continue;
            if (got.length > have.length) {
                added.sends += got.length - have.length;
                LOG.sends[s] = got.map(String);
            }
        }
        data.mine.forEach(function (m) {
            if (!m || !m.id || !Core.setup(m.setup)) return;
            var at = -1;
            MINE.forEach(function (x, i) { if (x.id === m.id) at = i; });
            var rec = {id: String(m.id), setup: m.setup, name: String(m.name || 'My problem'), grade: String(m.grade || '6B+'),
                angle: parseInt(m.angle, 10) || 40, start: String(m.start || ''), moves: String(m.moves || ''),
                end: String(m.end || ''), date: String(m.date || ''), modified: Number(m.modified) || 0};
            if (at < 0) {
                MINE.push(rec);
                added.mine++;
            } else if (rec.modified > (MINE[at].modified || 0)) {
                MINE[at] = rec;
                added.mine++;
            }
        });
        store('bl.log', LOG);
        store('bl.mine', MINE);
        closeModal();
        refresh();
        function some(n, word) {
            return n + ' ' + word + (n === 1 ? '' : 's');
        }
        toast('Added ' + some(added.fav, 'favourite') + ', ' + some(added.sends, 'send') + ', ' + some(added.mine, 'problem'));
    }

    function aboutDialog() {
        function list(items) {
            return el('ul', {}, items.map(function (t) { return el('li', {text: t}); }));
        }
        openModal('About this version', [
            el('p', {text: 'Board Lights in a browser: for trying the app, for an iPhone, and for a computer. The Android app does a good deal more.'}),
            el('h3', {text: 'Here'}),
            list(['The problems of every MoonBoard: 2016, Masters 2017 and 2019, 2024, the two Minis and 2010',
                'Search, grade and other filters, hold sets on the wall, six ways to sort',
                'The problem on a picture of its board',
                'Favourites and a log of your sends, kept on this device',
                'Setting problems of your own',
                'Lighting the wall where the browser has Bluetooth (Chrome, Edge) or through the desktop program',
                'A backup file to carry favourites, sends and your problems to another device']),
            el('h3', {text: 'Only in the Android app'}),
            list(['A home wall of two boards with holds beside the lights, and its colours',
                'Problems set by the AI, the endless climb, the games and the rest timers on the wall',
                'Beta, videos, sharing with climbers nearby',
                'The music and the climbing coaches']),
            el('p', {class: 'note', text: 'Favourites, sends and problems set here are not shared with the Android app.'}),
            el('p', {class: 'note', text: NOT_MOONBOARD}),
            el('p', {}, [el('a', {href: LINKS.app, target: '_blank', rel: 'noopener', text: 'Board Lights on GitHub'})])
        ]);
    }

    function menuDialog() {
        var file = el('input', {type: 'file', accept: '.json,application/json', class: 'hide'});
        file.addEventListener('change', function () {
            var f = file.files && file.files[0];
            if (!f) return;
            var rd = new FileReader();
            rd.onload = function () { restoreFrom(String(rd.result)); };
            rd.readAsText(f);
        });
        openModal('Menu', [
            button('Set a problem of your own', 'btn choice', function () { closeModal(); startEdit(null); }),
            button('Bluetooth and lights', 'btn choice', bluetoothDialog),
            button('Lights off', 'btn choice', function () { lightsOff(); closeModal(); }),
            button('Save a backup file', 'btn choice', function () { backupNow(); closeModal(); }),
            button('Add from a backup file', 'btn choice', function () { file.click(); }),
            file,
            button('About this version', 'btn choice', aboutDialog),
            button('Start screen', 'btn choice', function () { closeModal(); goHome(); })
        ]);
    }

    // --------------------------------------------------------------------------- the page

    function paintBar() {
        var s = Core.setup(S.setup), b = boards[S.setup];
        $('boardBtn').textContent = s.name + ' \u25BE';
        var two = b && b.angles.length > 1;
        $('angleBtn').hidden = !b || !b.angles.length;
        $('angleBtn').textContent = S.angle + '\u00B0' + (two ? ' \u21C4' : '');
        $('angleBtn').disabled = !two;
        var sort = Core.SORTS.filter(function (x) { return x.key === S.sort; })[0] || Core.SORTS[0];
        $('sortBtn').textContent = '\u21C5 ' + sort.name;
        $('homeBoard').textContent = s.name + ' \u25BE';
    }

    function paintBluetooth() {
        var st = Ble.state, b = $('lightBtn');
        if (!b) return;
        setAct('lightBtn', '\uD83D\uDCA1', st.connected ? 'Light it' : st.kind === 'none' ? 'No lights' : 'Connect', st.connected);
        b.classList.toggle('dim', st.kind === 'none');
        $('linkNote').textContent = st.note ? st.note : st.connected ? 'Lights: ' + st.name : '';
        $('linkNote').classList.toggle('warn', !!st.note);
    }

    function openBoard(key) {
        S.setup = key;
        saveSettings();
        current = null;
        editing = null;
        shown = [];
        $('main').classList.remove('show-problem', 'editing');
        $('list').scrollTop = 0;
        drawList(true);
        paintBar();
        paintProblem();
        $('empty').hidden = true;
        $('count').textContent = 'Loading ' + Core.setup(key).name + ' \u2026';
        return loadBoard(key).then(function (b) {
            if (S.setup !== key) return;
            // A wall is at one angle: the list is for 40 degrees or for 25, never both.
            if (b.angles.indexOf(S.angle) < 0) S.angle = b.angles.indexOf(40) >= 0 ? 40 : (b.angles[0] || 40);
            saveSettings();
            paintBar();
            refresh();
        }, function (e) {
            if (S.setup !== key) return;
            $('count').textContent = '';
            $('empty').hidden = false;
            $('empty').textContent = String((e && e.message) || e) + '. Check the connection and pick the board again.';
        });
    }

    function goHome() {
        if (pushed) {
            pushed = false;
            history.back();
        }
        closeProblem();
        $('home').hidden = false;
        $('main').hidden = true;
    }

    function begin() {
        $('home').hidden = true;
        $('main').hidden = false;
        $('empty').textContent = 'No problem fits the filters.';
        openBoard(S.setup);
    }

    var installEvent = null;

    function installNote() {
        var ua = navigator.userAgent || '';
        var ios = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
        var standalone = navigator.standalone === true || window.matchMedia('(display-mode: standalone)').matches;
        if (standalone) return '';
        if (ios) return 'To put it on the home screen: tap the Share button, then "Add to Home Screen".';
        return '';
    }

    function build() {
        var app = $('app');
        function link(text, href, cls) {
            return el('a', {class: cls || 'btn link', href: href, target: '_blank', rel: 'noopener', text: text});
        }
        /** A button of the bar under the board: a sign with a word under it, so six fit a phone. */
        function act(icon, label, tap) {
            return el('button', {class: 'act', type: 'button', onclick: tap},
                [el('span', {class: 'ic', text: icon}), el('span', {class: 'lb', text: label})]);
        }
        var installBtn = button('Install as an app', 'btn link', function () {
            if (!installEvent) return;
            installEvent.prompt();
            installEvent = null;
            installBtn.hidden = true;
        });
        installBtn.hidden = true;
        installBtn.id = 'installBtn';

        app.appendChild(el('div', {id: 'home', class: 'screen'}, [
            el('div', {class: 'homeBox'}, [
                el('h1', {text: 'Board Lights'}),
                el('p', {class: 'sub', text: 'Browser version'}),
                button('', 'pill big', boardDialog),
                button('Begin', 'btn primary begin', begin),
                el('p', {class: 'note', id: 'installNote', text: installNote()}),
                installBtn,
                el('div', {class: 'links'}, [
                    link('Real World Climbing on YouTube', LINKS.youtube),
                    link('MoonBoard app: Google Play', LINKS.play), link('MoonBoard app: App Store', LINKS.appStore),
                    link('moonboard.com', LINKS.community), link('moonclimbing.com', LINKS.shop)
                ]),
                el('div', {class: 'links small'}, [
                    link('Board Lights on GitHub', LINKS.app), link('LED box from a Raspberry Pi', LINKS.pi),
                    button('About this version', 'btn link', aboutDialog)
                ]),
                el('p', {class: 'note', text: NOT_MOONBOARD})
            ])
        ]));
        app.querySelector('#home .pill.big').id = 'homeBoard';

        var search = el('input', {id: 'search', type: 'search', placeholder: 'Search a name or a setter', autocomplete: 'off',
            autocapitalize: 'off', spellcheck: 'false', 'aria-label': 'Search'});
        search.value = S.text;
        var searchTimer = 0;
        search.addEventListener('input', function () {
            clearTimeout(searchTimer);
            searchTimer = setTimeout(function () {
                S.text = search.value;
                saveSettings();
                $('list').scrollTop = 0;
                refresh();
            }, 180);
        });

        var listPane = el('div', {id: 'listPane'}, [
            el('div', {class: 'bar'}, [
                button('', 'pill', boardDialog), button('', 'pill', function () {
                    var b = boards[S.setup];
                    if (!b || b.angles.length < 2) return;
                    S.angle = b.angles[(b.angles.indexOf(S.angle) + 1) % b.angles.length];
                    saveSettings();
                    paintBar();
                    $('list').scrollTop = 0;
                    refresh();
                }),
                el('span', {class: 'grow'}),
                button('\u22EE', 'pill menu', menuDialog)
            ]),
            el('div', {class: 'bar'}, [search]),
            el('div', {class: 'bar'}, [
                button('Filter', 'pill', filterDialog), button('', 'pill', sortDialog),
                el('span', {class: 'grow'}), el('span', {id: 'count'})
            ]),
            el('div', {id: 'list'}, [el('div', {id: 'spacer'}), el('div', {id: 'rows'}), el('div', {id: 'empty', hidden: true, text: 'No problem fits the filters.'})])
        ]);
        var bars = listPane.querySelectorAll('.bar');
        bars[0].children[0].id = 'boardBtn';
        bars[0].children[1].id = 'angleBtn';
        bars[0].children[3].setAttribute('aria-label', 'Menu');
        bars[2].children[0].id = 'filterBtn';
        bars[2].children[1].id = 'sortBtn';

        var problemPane = el('div', {id: 'problemPane'}, [
            el('div', {id: 'nothing', text: 'Pick a problem from the list.'}),
            el('div', {id: 'problemBody', hidden: true}, [
                el('div', {class: 'bar head'}, [
                    button('\u2039 List', 'pill backBtn', back),
                    el('div', {id: 'title'}),
                    el('span', {id: 'linkNote'})
                ]),
                el('div', {id: 'info'}),
                el('div', {class: 'bar editBar'}, [
                    el('input', {id: 'editName', type: 'text', placeholder: 'Name', maxlength: '60', autocomplete: 'off', 'aria-label': 'Name'}),
                    el('select', {id: 'editGrade', class: 'pick', 'aria-label': 'Grade'}),
                    el('select', {id: 'editAngle', class: 'pick', 'aria-label': 'Angle'})
                ]),
                el('div', {id: 'boardWrap'}, [el('canvas', {id: 'board'})]),
                el('div', {class: 'tabs viewBar'}, [
                    act('\u25C0', 'Previous', function () { step(-1); }),
                    act('\u2606', 'Favourite', toggleFav), act('\u2713', 'Log a send', logSend),
                    act('\uD83D\uDCA1', 'Lights', function () { light(false); }),
                    act('\u270E', 'Edit', function () { if (current && current.mine) startEdit(current); }),
                    act('\u25B6', 'Next', function () { step(1); })
                ]),
                el('div', {class: 'bar actions editBar'}, [
                    button('Cancel', 'pill', cancelEdit), button('Delete', 'pill danger', deleteEdit),
                    el('span', {class: 'grow'}), button('Save', 'pill primary', saveEdit)
                ])
            ])
        ]);
        var view = problemPane.querySelector('.viewBar').children;
        view[1].id = 'favBtn';
        view[2].id = 'sentBtn';
        view[3].id = 'lightBtn';
        view[4].id = 'editBtn';
        problemPane.querySelectorAll('.editBar')[1].children[1].id = 'deleteBtn';

        app.appendChild(el('div', {id: 'main', class: 'screen', hidden: true}, [listPane, problemPane]));
        app.appendChild(el('div', {id: 'modal', hidden: true}, [
            el('div', {class: 'sheet'}, [
                el('div', {class: 'sheetHead'}, [el('h2', {id: 'modalTitle'}), button('\u2715', 'pill', closeModal)]),
                el('div', {id: 'modalBody'})
            ])
        ]));
        app.querySelector('#modal .sheetHead button').setAttribute('aria-label', 'Close');
        app.appendChild(el('div', {id: 'toast'}));

        $('modal').addEventListener('click', function (e) { if (e.target === $('modal')) closeModal(); });
        $('list').addEventListener('scroll', function () { drawList(false); }, {passive: true});
        $('rows').addEventListener('click', function (e) {
            var t = e.target;
            while (t && t !== this && !(t.dataset && t.dataset.i !== undefined)) t = t.parentNode;
            if (t && t !== this) show(parseInt(t.dataset.i, 10));
        });
        $('board').addEventListener('click', tapBoard);
        // A sideways swipe over the board: the next or the previous problem.
        var swipe = null;
        $('boardWrap').addEventListener('touchstart', function (e) {
            swipe = e.touches.length === 1 ? {x: e.touches[0].clientX, y: e.touches[0].clientY} : null;
        }, {passive: true});
        $('boardWrap').addEventListener('touchend', function (e) {
            if (!swipe || editing || !e.changedTouches.length) return;
            var dx = e.changedTouches[0].clientX - swipe.x, dy = e.changedTouches[0].clientY - swipe.y;
            swipe = null;
            if (Math.abs(dx) > 60 && Math.abs(dx) > 2 * Math.abs(dy)) step(dx < 0 ? 1 : -1);
        }, {passive: true});
        $('editName').addEventListener('input', function () { if (editing) editing.name = this.value; });
        $('editGrade').addEventListener('change', function () { if (editing) editing.grade = this.value; });
        $('editAngle').addEventListener('change', function () { if (editing) editing.angle = parseInt(this.value, 10) || 40; });

        window.addEventListener('popstate', function () {
            if (!pushed) return;
            pushed = false;
            closeProblem();
        });
        window.addEventListener('resize', function () {
            drawList(true);
            drawBoard();
        });
        if (typeof ResizeObserver !== 'undefined') new ResizeObserver(function () { drawBoard(); }).observe($('boardWrap'));
        document.addEventListener('keydown', function (e) {
            var t = e.target && e.target.tagName;
            if (e.key === 'Escape' && !$('modal').hidden) closeModal();
            if (t === 'INPUT' || t === 'SELECT' || t === 'TEXTAREA' || !$('modal').hidden || $('main').hidden) return;
            if (e.key === 'ArrowRight' || e.key === 'ArrowDown') { step(1); e.preventDefault(); }
            else if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') { step(-1); e.preventDefault(); }
            else if (e.key === 'l' || e.key === 'L') light(false);
            else if (e.key === 'f' || e.key === 'F') toggleFav();
        });
        window.addEventListener('beforeinstallprompt', function (e) {
            e.preventDefault();
            installEvent = e;
            $('installBtn').hidden = false;
        });
    }

    build();
    paintBar();
    Ble.onChange(paintBluetooth);
    // The way to the lights is also written on the page itself, so a test can read it.
    Ble.init().then(function (st) { document.documentElement.setAttribute('data-lights', st.kind); });
    if ('serviceWorker' in navigator && location.protocol !== 'file:') {
        navigator.serviceWorker.register('sw.js').catch(function () { /* the app works without it, just not offline */ });
    }
    // For the tests: what is on the screen, without reading the page.
    self.BLApp = {
        state: function () {
            return {setup: S.setup, angle: S.angle, listed: shown.length, current: current && current.name,
                editing: !!editing, message: current ? Core.ledMessage(current, S.setup, S.lightAbove) : null};
        },
        backupText: backupText,
        restoreFrom: restoreFrom
    };
})();
