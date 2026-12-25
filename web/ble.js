/*
 * Board Lights, browser version: the Bluetooth link to an LED box.
 *
 * Two ways to the wall, whichever is there:
 *   "bridge"  the desktop program (desktop/board_lights_desktop.py) that serves this page does
 *             the Bluetooth itself and takes the messages over /ble/...;
 *   "web"     the browser's own Web Bluetooth (Chrome, Edge and other Chromium browsers).
 * Safari and Firefox have neither: there the app shows the problems without lighting them.
 */
(function (root) {
    'use strict';

    // The services an LED box may offer, and the characteristic of each that takes the text.
    var UART = '6e400001-b5a3-f393-e0a9-e50e24dcca9e', UART_RX = '6e400002-b5a3-f393-e0a9-e50e24dcca9e';
    var REDBEAR = '713d0000-503e-4c75-ba94-3148f18d941e', REDBEAR_WRITE = '713d0003-503e-4c75-ba94-3148f18d941e';
    var LEGACY3 = '2c9285bc-dfd0-4fd8-a13d-393660f8a060', LEGACY3_WRITE = '5b2bf25f-9a69-4a5a-8788-6f3ddcb97fc4';
    var PROFILES = [[UART, UART_RX], [REDBEAR, REDBEAR_WRITE], [LEGACY3, LEGACY3_WRITE]];
    /** A message goes out in pieces this long: what every box takes. */
    var CHUNK = 20;

    var state = {
        kind: 'none',       // 'bridge', 'web' or 'none'
        bridge: '',         // what the desktop program uses for Bluetooth
        why: '',            // why the desktop program has no Bluetooth, if it said
        connected: false,
        name: '',
        note: ''            // the last thing that went wrong, for the screen
    };
    var listeners = [];
    var device = null, characteristic = null, noResponse = false;   // web
    var bridgeId = null;                                              // bridge
    var pending = null, running = false, lastSent = null;

    function changed() {
        for (var i = 0; i < listeners.length; i++) listeners[i](state);
    }

    function onChange(f) {
        listeners.push(f);
    }

    function fetchJson(path, body, ms) {
        var ctl = typeof AbortController !== 'undefined' ? new AbortController() : null;
        var timer = ctl ? setTimeout(function () { ctl.abort(); }, ms || 30000) : 0;
        var opts = body === undefined ? {} : {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)};
        if (ctl) opts.signal = ctl.signal;
        return fetch(path, opts).then(function (r) {
            return r.json().then(function (j) {
                if (!r.ok || (j && j.error)) throw new Error((j && j.error) || ('The desktop program answered ' + r.status));
                return j;
            });
        }).then(function (j) {
            clearTimeout(timer);
            return j;
        }, function (e) {
            clearTimeout(timer);
            throw e && e.name === 'AbortError' ? new Error('The desktop program did not answer') : e;
        });
    }

    /** Finds out which way to the wall there is. */
    function init() {
        var local = /^(localhost|127\.0\.0\.1|\[::1\])$/.test(location.hostname);
        var ask = local ? fetchJson('/ble/status', undefined, 2500).catch(function () { return null; }) : Promise.resolve(null);
        return ask.then(function (j) {
            if (j && j.bridge) {
                state.kind = 'bridge';
                state.bridge = j.bridge;
                if (j.connected && j.connected.length) {
                    bridgeId = j.connected[0].id;
                    state.name = j.connected[0].name;
                    state.connected = true;
                }
            } else if (navigator.bluetooth && navigator.bluetooth.requestDevice) {
                state.kind = 'web';
            } else {
                state.kind = 'none';
            }
            if (j && !j.bridge && j.why) state.why = j.why;
            changed();
            return state;
        });
    }

    // ------------------------------------------------------------- the browser's own Bluetooth

    function findCharacteristic(server) {
        var i = 0;
        function next() {
            if (i >= PROFILES.length) throw new Error((device.name || 'This device') + ' is not a MoonBoard LED box');
            var p = PROFILES[i++];
            return server.getPrimaryService(p[0]).then(function (svc) {
                return svc.getCharacteristic(p[1]);
            }).then(function (c) { return c; }, next);
        }
        return next();
    }

    function openWeb() {
        return device.gatt.connect().then(findCharacteristic).then(function (c) {
            characteristic = c;
            // Like the official app: without an answer for each piece where the box allows it.
            noResponse = !!(c.properties && c.properties.writeWithoutResponse);
            state.connected = true;
            state.name = device.name || 'LED box';
            state.note = '';
            changed();
        });
    }

    /**
     * Opens the browser's list of Bluetooth devices; it must be called from a tap.
     * @param every list every device near, not just the ones that look like an LED box
     */
    function pickWeb(every) {
        var services = [UART, REDBEAR, LEGACY3];
        var opts = every ? {acceptAllDevices: true, optionalServices: services} : {
            filters: [{services: [UART]}, {services: [REDBEAR]}, {services: [LEGACY3]},
                {namePrefix: 'MoonBoard'}, {namePrefix: 'Moonboard'}, {namePrefix: 'MOONBOARD'}, {namePrefix: 'moonboard'}],
            optionalServices: services
        };
        return navigator.bluetooth.requestDevice(opts).then(function (d) {
            if (device && device !== d && device.gatt && device.gatt.connected) device.gatt.disconnect();
            device = d;
            d.addEventListener('gattserverdisconnected', function () {
                if (d !== device) return;
                characteristic = null;
                state.connected = false;
                changed();
            });
            return openWeb();
        });
    }

    function writeWeb(text) {
        var ready = device && device.gatt.connected && characteristic ? Promise.resolve() : device ? openWeb()
            : Promise.reject(new Error('No LED box is connected'));
        return ready.then(function () {
            var bytes = new TextEncoder().encode(text), at = 0;
            function piece() {
                if (at >= bytes.length) return undefined;
                var part = bytes.slice(at, at + CHUNK);
                at += CHUNK;
                var c = characteristic;
                var w = noResponse && c.writeValueWithoutResponse ? c.writeValueWithoutResponse(part)
                    : c.writeValueWithResponse ? c.writeValueWithResponse(part) : c.writeValue(part);
                return w.then(piece);
            }
            return piece();
        });
    }

    // ------------------------------------------------------------------ the desktop program

    /** The LED boxes the desktop program can see: [{id, name, signal}]. Takes some seconds. */
    function scan(every) {
        return fetchJson('/ble/scan', {all: !!every}, 40000).then(function (j) { return j.devices || []; });
    }

    function connectBridge(id, name) {
        return fetchJson('/ble/connect', {id: id}, 40000).then(function (j) {
            bridgeId = id;
            state.connected = true;
            state.name = (j && j.name) || name || 'LED box';
            state.note = '';
            changed();
        });
    }

    function writeBridge(text) {
        if (!bridgeId) return Promise.reject(new Error('No LED box is connected'));
        return fetchJson('/ble/send', {id: bridgeId, text: text}, 20000).catch(function (e) {
            // The program says so when the box has gone.
            if (/not connected/i.test(e.message)) {
                state.connected = false;
                changed();
            }
            throw e;
        });
    }

    // ----------------------------------------------------------------------------- both ways

    function pump() {
        if (pending === null) {
            running = false;
            return;
        }
        running = true;
        var text = pending;
        pending = null;
        var w = state.kind === 'bridge' ? writeBridge(text) : state.kind === 'web' ? writeWeb(text)
            : Promise.reject(new Error('This browser has no Bluetooth'));
        w.then(function () {
            lastSent = text;
            if (state.note) {
                state.note = '';
                changed();
            }
        }, function (e) {
            state.note = String((e && e.message) || e);
            changed();
        }).then(pump);
    }

    /** Sends a message to the box. A newer one replaces one that is still waiting its turn. */
    function send(text) {
        pending = text;
        if (!running) pump();
    }

    function disconnect() {
        var done = Promise.resolve();
        if (state.kind === 'web' && device) {
            if (device.gatt && device.gatt.connected) device.gatt.disconnect();
            device = null;
            characteristic = null;
        } else if (state.kind === 'bridge' && bridgeId) {
            done = fetchJson('/ble/disconnect', {id: bridgeId}, 15000).catch(function () { return null; });
            bridgeId = null;
        }
        state.connected = false;
        state.name = '';
        lastSent = null;
        changed();
        return done;
    }

    root.BLBle = {
        state: state, init: init, onChange: onChange, pickWeb: pickWeb, scan: scan, connectBridge: connectBridge,
        send: send, disconnect: disconnect,
        lastSent: function () { return lastSent; }
    };
})(typeof self !== 'undefined' ? self : this);
