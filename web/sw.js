/*
 * Board Lights, browser version: keeps the app and the boards you have opened on the device,
 * so it starts without a connection. The pages come from the network when there is one (so an
 * update shows at once) and from the copy kept here when there is none; the problem lists and
 * pictures, which only change with a release, come from the copy.
 */
var VERSION = 'board-lights-web-1';
var SHELL = ['./', 'index.html', 'app.css', 'core.js', 'ble.js', 'app.js', 'manifest.webmanifest',
    'icon-192.png', 'icon-512.png', 'apple-touch-icon.png'];

self.addEventListener('install', function (e) {
    e.waitUntil(caches.open(VERSION).then(function (c) { return c.addAll(SHELL); }).then(function () { return self.skipWaiting(); }));
});

self.addEventListener('activate', function (e) {
    e.waitUntil(caches.keys().then(function (keys) {
        return Promise.all(keys.filter(function (k) { return k !== VERSION; }).map(function (k) { return caches.delete(k); }));
    }).then(function () { return self.clients.claim(); }));
});

self.addEventListener('fetch', function (e) {
    var req = e.request;
    if (req.method !== 'GET') return;
    var url = new URL(req.url);
    if (url.origin !== self.location.origin || url.pathname.indexOf('/ble/') === 0) return;
    if (url.pathname.indexOf('/assets/') >= 0) {
        e.respondWith(caches.open(VERSION).then(function (c) {
            return c.match(req).then(function (hit) {
                return hit || fetch(req).then(function (r) {
                    if (r.ok) c.put(req, r.clone());
                    return r;
                });
            });
        }));
        return;
    }
    e.respondWith(fetch(req).then(function (r) {
        if (r.ok) {
            var copy = r.clone();
            caches.open(VERSION).then(function (c) { c.put(req, copy); });
        }
        return r;
    }, function () {
        return caches.match(req).then(function (hit) { return hit || caches.match('index.html'); });
    }));
});
