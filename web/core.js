/*
 * Board Lights, browser version: the boards, the problems and the message for the lights.
 * Nothing here touches the page, so the same file runs under Node for the tests.
 */
(function (root) {
    'use strict';

    var COLS = 11;

    /** Every board type, by the key used in the file names. */
    var SETUPS = [
        {key: '2016', name: 'MoonBoard 2016', rows: 18},
        {key: '2017', name: 'MoonBoard Masters 2017', rows: 18},
        {key: '2019', name: 'MoonBoard Masters 2019', rows: 18},
        {key: '2024', name: 'MoonBoard 2024', rows: 18},
        {key: 'mini2020', name: 'Mini MoonBoard 2020', rows: 12},
        {key: 'mini2025', name: 'Mini MoonBoard 2025', rows: 12},
        {key: '2010', name: 'MoonBoard 2010', rows: 18}
    ];

    function setup(key) {
        for (var i = 0; i < SETUPS.length; i++) if (SETUPS[i].key === key) return SETUPS[i];
        return null;
    }

    function rows(key) {
        var s = setup(key);
        return s ? s.rows : 18;
    }

    // Font grades in order, with their V grades.
    var FONT = ['5+', '6A', '6A+', '6B', '6B+', '6C', '6C+', '7A', '7A+',
        '7B', '7B+', '7C', '7C+', '8A', '8A+', '8B', '8B+', '8C', '8C+'];
    var V = ['V1', 'V2', 'V3', 'V4', 'V4', 'V5', 'V5', 'V6', 'V7',
        'V8', 'V8', 'V9', 'V10', 'V11', 'V12', 'V13', 'V14', 'V15', 'V16'];
    var LOW = '5';

    /** A grade's step: 0 = 5+ ... 18 = 8C+, -1 for "5", -2 if it is not a grade. */
    function step(grade) {
        var g = String(grade || '').trim().toUpperCase();
        if (g === LOW) return -1;
        var i = FONT.indexOf(g);
        return i < 0 ? -2 : i;
    }

    function gradeName(s) {
        return s < 0 ? LOW : FONT[Math.min(s, FONT.length - 1)];
    }

    function gradeLabel(grade) {
        var s = step(grade);
        if (s === -1) return LOW + ' / V0';
        return s < 0 ? String(grade || '?') : FONT[s] + ' / ' + V[s];
    }

    /** "e5" or " E5 " as "E5"; null if it is not a place on a board. */
    function canonical(h) {
        h = String(h || '').trim().toUpperCase();
        return /^[A-K]([1-9]|1[0-8])$/.test(h) ? h : null;
    }

    function col(h) {
        return h.charCodeAt(0) - 65;
    }

    function row(h) {
        return parseInt(h.substring(1), 10);
    }

    function holdName(c, r) {
        return String.fromCharCode(65 + c) + r;
    }

    /**
     * The holds of a list such as "E8,H10,G13". A hold with a set in front ("2016:E5", the
     * Android app's mixed wall) or marked for the feet ("E5f") is not one this version knows:
     * it is left out.
     */
    function split(s, seen) {
        var out = [];
        if (!s) return out;
        var parts = String(s).split(',');
        for (var i = 0; i < parts.length; i++) {
            var t = parts[i].trim();
            if (!t || t.charAt(t.length - 1) === 'f') continue;
            var h = canonical(t);
            if (h && !seen[h]) {
                seen[h] = true;
                out.push(h);
            }
        }
        return out;
    }

    /** The holds of a problem by what they are for; worked out once. */
    function holdsOf(p) {
        if (!p._h) {
            // A hold counts once, in the first role it has, as on the wall's light.
            var seen = {};
            var start = split(p.start, seen), moves = split(p.moves, seen), end = split(p.end, seen);
            p._h = {start: start, moves: moves, end: end};
        }
        return p._h;
    }

    function holdCount(p) {
        var h = holdsOf(p);
        return h.start.length + h.moves.length + h.end.length;
    }

    /** Names a climb: the same holds in the same roles at the same angle on the same board. */
    function key(p, setupKey) {
        if (!p._k) {
            var h = holdsOf(p);
            p._k = setupKey + '|' + p.angle + '|' + h.start.slice().sort().join(',') + '|'
                + h.moves.slice().sort().join(',') + '|' + h.end.slice().sort().join(',');
        }
        return p._k;
    }

    /** One line of a problem file; null if it is not a problem. */
    function fromTsv(line) {
        var f = line.split('\t');
        if (f.length < 9) return null;
        return {
            name: f[0], grade: f[1], setter: f[2], repeats: parseInt(f[3], 10) || 0, bench: f[4] === '1',
            angle: parseInt(f[5], 10) || 0, start: f[6], moves: f[7], end: f[8],
            date: f.length > 9 ? f[9] : '', stars: f.length > 10 ? parseFloat(f[10]) || 0 : 0,
            step: step(f[1])
        };
    }

    /** A whole problem file: a heading line, then one problem a line. */
    function parseProblems(text) {
        var out = [], from = 0, n = text.length, first = true;
        while (from < n) {
            var to = text.indexOf('\n', from);
            if (to < 0) to = n;
            var line = text.substring(from, to);
            if (line.charAt(line.length - 1) === '\r') line = line.substring(0, line.length - 1);
            from = to + 1;
            if (first) {
                first = false;
                if (line.lastIndexOf('name\t', 0) === 0) continue;
            }
            if (!line) continue;
            var p = fromTsv(line);
            if (p) out.push(p);
        }
        return out;
    }

    /**
     * A board's hold-set file: a line for each hold, "E5 <tab> picture number <tab> set name".
     * The pictures of a set's holds are holds_<board>_<number>.webp.
     */
    function parseHoldSets(text) {
        var setOf = {}, names = [], ids = {};
        var lines = text.split('\n');
        for (var i = 0; i < lines.length; i++) {
            var f = lines[i].replace(/\r$/, '').split('\t');
            if (f.length < 3) continue;
            var h = canonical(f[0]);
            if (!h) continue;
            setOf[h] = f[2];
            if (names.indexOf(f[2]) < 0) {
                names.push(f[2]);
                var id = parseInt(f[1], 10);
                if (!isNaN(id)) ids[f[2]] = id;
            }
        }
        names.sort();
        return {setOf: setOf, names: names, ids: ids};
    }

    /** Whether the wall has every hold of the problem: each is a hold of a set that is on the wall. */
    function canClimb(p, sets, off) {
        if (!sets) return true;
        var h = holdsOf(p), lists = [h.start, h.moves, h.end];
        for (var l = 0; l < 3; l++) {
            for (var i = 0; i < lists[l].length; i++) {
                var name = sets.setOf[lists[l][i]];
                if (!name || (off && off[name])) return false;
            }
        }
        return true;
    }

    /** The photo of a board with exactly these hold sets taken off, if we have one. */
    function photoName(setupKey, off) {
        var gone = [];
        for (var k in off) if (off[k]) gone.push(k);
        var n = gone.sort().join('|');
        if (setupKey === '2016' || setupKey === '2019') return n === '' ? 'bg_' + setupKey + '.jpg' : null;
        if (setupKey === '2017') return n === 'Wooden Holds' ? 'bg_2017.jpg' : null;
        if (setupKey === '2024') {
            if (n === '') return 'bg_2024_all.jpg';
            return n === 'Wooden Holds|Wooden Holds B|Wooden Holds C' ? 'bg_2024.jpg' : null;
        }
        return null;
    }

    function artName(setupKey) {
        return rows(setupKey) === 12 ? 'art_mini.jpg' : 'art_full.jpg';
    }

    /** The pictures of the hold sets that are on the wall, lowest number first. */
    function setPictures(setupKey, sets, off) {
        var out = [];
        if (!sets) return out;
        var nums = [];
        for (var i = 0; i < sets.names.length; i++) {
            var name = sets.names[i];
            if (!(off && off[name]) && sets.ids[name] !== undefined) nums.push(sets.ids[name]);
        }
        nums.sort(function (a, b) { return a - b; });
        for (var j = 0; j < nums.length; j++) out.push('holds_' + setupKey + '_' + nums[j] + '.webp');
        return out;
    }

    /**
     * The LED of a hold on a board with this many rows: the strip runs up column A, down
     * column B, up column C, and so on.
     */
    function ledIndex(c, r, boardRows) {
        return c % 2 === 0 ? c * boardRows + (r - 1) : c * boardRows + (boardRows - r);
    }

    /**
     * What an LED box is sent to show a problem: "l#S69,P82,E54#" with S a start hold (green),
     * P a hold (blue) and E a finish hold (red), each with its LED. In front of it "~M*" tells
     * the box it is a Mini (12 rows) and "~D*" to light the LED above each hold as well
     * ("~D,M*" for both). An LED is named once: the first role wins.
     */
    function ledMessage(p, setupKey, lightAbove) {
        var boardRows = rows(setupKey), h = holdsOf(p), sent = {}, parts = [];
        var roles = [['S', h.start], ['P', h.moves], ['E', h.end]];
        for (var r = 0; r < 3; r++) {
            var list = roles[r][1];
            for (var i = 0; i < list.length; i++) {
                if (row(list[i]) > boardRows) continue;
                var led = ledIndex(col(list[i]), row(list[i]), boardRows);
                if (sent[led]) continue;
                sent[led] = true;
                parts.push(roles[r][0] + led);
            }
        }
        if (!parts.length) return 'l##';
        return ledFlags(setupKey, lightAbove) + 'l#' + parts.join(',') + '#';
    }

    function ledFlags(setupKey, lightAbove) {
        var f = [];
        if (lightAbove) f.push('D');
        if (rows(setupKey) === 12) f.push('M');
        return f.length ? '~' + f.join(',') + '*' : '';
    }

    var LIGHTS_OFF = 'l##';

    var SORTS = [
        {key: 'repeats', name: 'Most repeats'},
        {key: 'easy', name: 'Grade, easy first'},
        {key: 'hard', name: 'Grade, hard first'},
        {key: 'new', name: 'Newest'},
        {key: 'stars', name: 'Best rated'},
        {key: 'name', name: 'Name'}
    ];

    function byName(a, b) {
        return a.name < b.name ? -1 : a.name > b.name ? 1 : 0;
    }

    function sorter(sortKey) {
        switch (sortKey) {
            case 'easy': return function (a, b) { return a.step - b.step || b.repeats - a.repeats || byName(a, b); };
            case 'hard': return function (a, b) { return b.step - a.step || b.repeats - a.repeats || byName(a, b); };
            case 'new': return function (a, b) { return a.date < b.date ? 1 : a.date > b.date ? -1 : b.repeats - a.repeats; };
            case 'stars': return function (a, b) { return b.stars - a.stars || b.repeats - a.repeats || byName(a, b); };
            case 'name': return byName;
            default: return function (a, b) { return b.repeats - a.repeats || byName(a, b); };
        }
    }

    /**
     * The problems to list.
     * want: angle (0 = any), min and max (grade steps), bench, fav, mine, hideSent, minRepeats,
     *       text (every word must be in the name, the setter or the grade), sort
     * have: setup, sets and off (hold sets), fav and sends (by key())
     */
    function choose(problems, want, have) {
        var words = String(want.text || '').toLowerCase().split(/\s+/).filter(function (w) { return w; });
        var min = want.min === undefined ? -1 : want.min, max = want.max === undefined ? FONT.length - 1 : want.max;
        var allGrades = min <= -1 && max >= FONT.length - 1;
        var out = [];
        for (var i = 0; i < problems.length; i++) {
            var p = problems[i];
            if (want.angle && p.angle && p.angle !== want.angle) continue;
            if (!allGrades && (p.step < min || p.step > max)) continue;
            if (want.bench && !p.bench) continue;
            if (want.mine && !p.mine) continue;
            if (want.minRepeats && p.repeats < want.minRepeats && !p.mine) continue;
            if (words.length) {
                if (!p._q) p._q = (p.name + ' ' + p.setter + ' ' + p.grade).toLowerCase();
                var all = true;
                for (var w = 0; w < words.length && all; w++) all = p._q.indexOf(words[w]) >= 0;
                if (!all) continue;
            }
            if (want.fav || want.hideSent) {
                var k = key(p, have.setup);
                if (want.fav && !(have.fav && have.fav[k])) continue;
                if (want.hideSent && have.sends && have.sends[k] && have.sends[k].length) continue;
            }
            if (!canClimb(p, have.sets, have.off)) continue;
            out.push(p);
        }
        out.sort(sorter(want.sort));
        return out;
    }

    /** The angles a list has problems for, lowest first. */
    function angles(problems) {
        var seen = {}, out = [];
        for (var i = 0; i < problems.length; i++) {
            var a = problems[i].angle;
            if (a && !seen[a]) {
                seen[a] = true;
                out.push(a);
            }
        }
        return out.sort(function (a, b) { return a - b; });
    }

    function stars(n) {
        if (!(n > 0)) return '';
        var k = Math.max(1, Math.min(5, Math.round(n))), s = '';
        for (var i = 0; i < 5; i++) s += i < k ? '\u2605' : '\u2606';
        return s;
    }

    var api = {
        COLS: COLS, SETUPS: SETUPS, FONT: FONT, V: V, SORTS: SORTS, LIGHTS_OFF: LIGHTS_OFF,
        setup: setup, rows: rows, step: step, gradeName: gradeName, gradeLabel: gradeLabel,
        canonical: canonical, col: col, row: row, holdName: holdName, holdsOf: holdsOf, holdCount: holdCount,
        key: key, fromTsv: fromTsv, parseProblems: parseProblems, parseHoldSets: parseHoldSets,
        canClimb: canClimb, photoName: photoName, artName: artName, setPictures: setPictures,
        ledIndex: ledIndex, ledMessage: ledMessage, ledFlags: ledFlags, choose: choose, angles: angles, stars: stars
    };
    if (typeof module !== 'undefined' && module.exports) module.exports = api;
    else root.BLCore = api;
})(typeof self !== 'undefined' ? self : this);
