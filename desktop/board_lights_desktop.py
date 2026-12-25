#!/usr/bin/env python3
"""
Board Lights on a desktop computer (Linux or Windows).

Serves the browser version (../web, with the app's own files in ../assets) to this computer
only, opens it in a window of its own, and does the Bluetooth for it where it can:

  * on Linux through BlueZ, the system's Bluetooth service: nothing to install;
  * with the "bleak" package where that is installed (Windows, Linux, macOS);
  * otherwise the page uses the browser's own Bluetooth, which Chrome and Edge have.

Only Python's standard library is needed to run it.

    python3 board_lights_desktop.py              start it
    python3 board_lights_desktop.py --help       the options
"""

import argparse
import concurrent.futures
import http.server
import json
import os
import re
import shutil
import subprocess
import sys
import threading
import time
import urllib.parse
import webbrowser

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SERVED = ('web', 'assets')

# The services an LED box may offer, and the characteristic of each that takes the text.
PROFILES = (
    ('6e400001-b5a3-f393-e0a9-e50e24dcca9e', '6e400002-b5a3-f393-e0a9-e50e24dcca9e'),
    ('713d0000-503e-4c75-ba94-3148f18d941e', '713d0003-503e-4c75-ba94-3148f18d941e'),
    ('2c9285bc-dfd0-4fd8-a13d-393660f8a060', '5b2bf25f-9a69-4a5a-8788-6f3ddcb97fc4'),
)
SERVICES = tuple(p[0] for p in PROFILES)
WRITES = tuple(p[1] for p in PROFILES)
CHUNK = 20          # a message goes out in pieces this long: what every box takes
LOOK_SECONDS = 6.0

TYPES = {
    '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
    '.json': 'application/json', '.webmanifest': 'application/manifest+json', '.png': 'image/png',
    '.jpg': 'image/jpeg', '.webp': 'image/webp', '.gz': 'application/gzip', '.txt': 'text/plain; charset=utf-8',
    '.tsv': 'text/plain; charset=utf-8', '.bin': 'application/octet-stream', '.ico': 'image/x-icon',
}


class BluetoothError(Exception):
    """Something the climber should read: the box is off, Bluetooth is off, and so on."""


def looks_like_box(name, uuids):
    return 'moon' in (name or '').lower() or any(u in SERVICES for u in uuids)


def in_order(devices):
    """LED boxes first, then the strongest signal first."""
    return sorted(devices, key=lambda d: (not d['box'], -(d['signal'] if d['signal'] is not None else -999)))


def pieces(text):
    data = text.encode('ascii', 'replace')
    return [data[i:i + CHUNK] for i in range(0, len(data), CHUNK)]


class BluezBackend:
    """Linux: BlueZ over D-Bus, with the GLib bindings most desktops have (python3-gi)."""

    name = 'BlueZ'

    def __init__(self):
        from gi.repository import Gio, GLib
        self.Gio, self.GLib = Gio, GLib
        self.bus = Gio.bus_get_sync(Gio.BusType.SYSTEM, None)
        self.links = {}         # device path -> {'name', 'char', 'noresp'}
        self._objects()         # fails here when BlueZ is not running

    def _call(self, path, iface, method, args=None, timeout=10000):
        try:
            r = self.bus.call_sync('org.bluez', path, iface, method, args, None,
                                   self.Gio.DBusCallFlags.NONE, timeout, None)
        except self.GLib.Error as e:
            raise BluetoothError(re.sub(r'^GDBus\.Error:[\w.]+:\s*', '', e.message or 'Bluetooth error'))
        return r.unpack() if r is not None else ()

    def _objects(self):
        return self._call('/', 'org.freedesktop.DBus.ObjectManager', 'GetManagedObjects')[0]

    def _adapter(self, objs):
        for path in sorted(objs):
            props = objs[path].get('org.bluez.Adapter1')
            if props is not None:
                if not props.get('Powered'):
                    raise BluetoothError("This computer's Bluetooth is switched off. Switch it on and look again.")
                return path
        raise BluetoothError('This computer has no Bluetooth adapter.')

    def scan(self, every):
        adapter = self._adapter(self._objects())
        le = self.GLib.Variant('(a{sv})', ({'Transport': self.GLib.Variant('s', 'le')},))
        try:
            self._call(adapter, 'org.bluez.Adapter1', 'SetDiscoveryFilter', le)
        except BluetoothError:
            pass                # an old BlueZ: it looks for every kind of device, which also works
        started = True
        try:
            self._call(adapter, 'org.bluez.Adapter1', 'StartDiscovery')
        except BluetoothError as e:
            if 'in progress' not in str(e).lower():
                raise
            started = False     # something else on this computer is looking already
        time.sleep(LOOK_SECONDS)
        objs = self._objects()
        if started:
            try:
                self._call(adapter, 'org.bluez.Adapter1', 'StopDiscovery')
            except BluetoothError:
                pass
        out = []
        for path, ifaces in objs.items():
            d = ifaces.get('org.bluez.Device1')
            if d is None or not path.startswith(adapter + '/'):
                continue
            # BlueZ also remembers devices from earlier: only those heard now, or connected.
            if 'RSSI' not in d and not d.get('Connected'):
                continue
            name = d.get('Name') or d.get('Alias') or ''
            box = looks_like_box(name, [u.lower() for u in d.get('UUIDs', [])])
            if box or every:
                out.append({'id': path, 'name': name or d.get('Address', 'No name'), 'signal': d.get('RSSI'), 'box': box})
        return in_order(out)

    def connect(self, path):
        objs = self._objects()
        d = objs.get(path, {}).get('org.bluez.Device1')
        if d is None:
            raise BluetoothError('That device has gone: look again.')
        name = d.get('Name') or d.get('Alias') or 'LED box'
        if not d.get('Connected'):
            self._call(path, 'org.bluez.Device1', 'Connect', timeout=30000)
        deadline = time.time() + 15
        while True:
            objs = self._objects()
            if objs.get(path, {}).get('org.bluez.Device1', {}).get('ServicesResolved'):
                break
            if time.time() > deadline:
                raise BluetoothError(name + ' connected but did not say what it offers. Try again.')
            time.sleep(0.25)
        best = None
        for p, ifaces in objs.items():
            c = ifaces.get('org.bluez.GattCharacteristic1')
            if c is None or not p.startswith(path + '/'):
                continue
            uuid = c.get('UUID', '').lower()
            if uuid in WRITES and (best is None or WRITES.index(uuid) < best[0]):
                best = (WRITES.index(uuid), p, 'write-without-response' in c.get('Flags', []))
        if best is None:
            try:
                self._call(path, 'org.bluez.Device1', 'Disconnect')
            except BluetoothError:
                pass
            raise BluetoothError(name + ' is not a MoonBoard LED box.')
        self.links[path] = {'name': name, 'char': best[1], 'noresp': best[2]}
        return {'name': name}

    def send(self, path, text):
        link = self.links.get(path)
        if link is None:
            raise BluetoothError('Not connected to an LED box.')
        # Like the official app: without an answer for each piece where the box allows it.
        how = self.GLib.Variant('s', 'command' if link['noresp'] else 'request')
        for part in pieces(text):
            args = self.GLib.Variant('(aya{sv})', (part, {'type': how}))
            try:
                self._call(link['char'], 'org.bluez.GattCharacteristic1', 'WriteValue', args, timeout=8000)
            except BluetoothError as e:
                if 'not connected' in str(e).lower():
                    self.links.pop(path, None)
                    raise BluetoothError('Not connected: ' + link['name'] + ' has gone.')
                raise
            if link['noresp']:
                time.sleep(0.012)       # nothing tells us the piece is out: leave the box time for it

    def disconnect(self, path):
        if self.links.pop(path, None) is not None:
            try:
                self._call(path, 'org.bluez.Device1', 'Disconnect')
            except BluetoothError:
                pass

    def connected(self):
        if not self.links:
            return []
        objs = self._objects()
        for path in list(self.links):
            if not objs.get(path, {}).get('org.bluez.Device1', {}).get('Connected'):
                del self.links[path]
        return [{'id': p, 'name': l['name']} for p, l in self.links.items()]

    def close(self):
        for path in list(self.links):
            self.disconnect(path)


class BleakBackend:
    """Any system the "bleak" package runs on (pip install bleak). Written for Windows; not yet run there."""

    name = 'bleak'

    def __init__(self):
        import asyncio
        import bleak
        self.asyncio, self.bleak = asyncio, bleak
        self.loop = asyncio.new_event_loop()
        threading.Thread(target=self.loop.run_forever, daemon=True).start()
        self.seen = {}          # address -> the device as the last look found it
        self.links = {}         # address -> {'name', 'client', 'char', 'noresp'}

    def _run(self, coro, timeout):
        fut = self.asyncio.run_coroutine_threadsafe(coro, self.loop)
        try:
            return fut.result(timeout)
        except BluetoothError:
            raise
        except concurrent.futures.TimeoutError:
            fut.cancel()
            raise BluetoothError('Bluetooth did not answer in time.')
        except Exception as e:      # whatever the system's Bluetooth says, for the screen
            raise BluetoothError(str(e) or e.__class__.__name__)

    def scan(self, every):
        found = self._run(self.bleak.BleakScanner.discover(timeout=LOOK_SECONDS, return_adv=True), LOOK_SECONDS + 20)
        out = []
        for address, (dev, adv) in found.items():
            name = adv.local_name or dev.name or ''
            box = looks_like_box(name, [u.lower() for u in (adv.service_uuids or [])])
            self.seen[address] = dev
            if box or every:
                out.append({'id': address, 'name': name or address, 'signal': adv.rssi, 'box': box})
        return in_order(out)

    def connect(self, address):
        target = self.seen.get(address, address)
        name = getattr(target, 'name', None) or 'LED box'

        async def go():
            client = self.bleak.BleakClient(target)
            await client.connect()
            for service, write in PROFILES:
                svc = client.services.get_service(service)
                ch = svc.get_characteristic(write) if svc is not None else None
                if ch is not None:
                    return client, ch
            await client.disconnect()
            raise BluetoothError(name + ' is not a MoonBoard LED box.')

        client, ch = self._run(go(), 45)
        self.links[address] = {'name': name, 'client': client, 'char': ch,
                               'noresp': 'write-without-response' in ch.properties}
        return {'name': name}

    def send(self, address, text):
        link = self.links.get(address)
        if link is None or not link['client'].is_connected:
            self.links.pop(address, None)
            raise BluetoothError('Not connected to an LED box.')

        async def go():
            for part in pieces(text):
                await link['client'].write_gatt_char(link['char'], part, response=not link['noresp'])

        self._run(go(), 20)

    def disconnect(self, address):
        link = self.links.pop(address, None)
        if link is not None:
            try:
                self._run(link['client'].disconnect(), 15)
            except BluetoothError:
                pass

    def connected(self):
        for address in list(self.links):
            if not self.links[address]['client'].is_connected:
                del self.links[address]
        return [{'id': a, 'name': l['name']} for a, l in self.links.items()]

    def close(self):
        for address in list(self.links):
            self.disconnect(address)


def pick_backend(want):
    """The Bluetooth this program does itself, and if none, why."""
    tried = []
    order = {'auto': ('bluez', 'bleak') if sys.platform.startswith('linux') else ('bleak',),
             'bluez': ('bluez',), 'bleak': ('bleak',), 'browser': ()}[want]
    for kind in order:
        try:
            return (BluezBackend() if kind == 'bluez' else BleakBackend()), ''
        except Exception as e:      # not installed, or the Bluetooth service is not running
            tried.append(('BlueZ' if kind == 'bluez' else 'the bleak package') + ' is not usable here ('
                         + (str(e) or e.__class__.__name__) + ')')
    if want == 'browser':
        return None, 'It was started with --bluetooth browser.'
    return None, '; '.join(tried) + '.'


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    server_version = 'BoardLights'
    backend = None
    why = ''
    lock = threading.Lock()         # one Bluetooth job at a time
    quiet = True

    def log_message(self, fmt, *args):
        if not self.quiet:
            sys.stderr.write('%s %s\n' % (self.log_date_time_string(), fmt % args))

    def _send(self, code, body, ctype, extra=None):
        self.send_response(code)
        self.send_header('Content-Type', ctype)
        self.send_header('Content-Length', str(len(body)))
        self.send_header('X-Content-Type-Options', 'nosniff')
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        try:
            self.end_headers()
            if self.command != 'HEAD':
                self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            self.close_connection = True        # the browser went away before the answer was out

    def _json(self, code, data):
        self._send(code, json.dumps(data).encode('utf-8'), 'application/json', {'Cache-Control': 'no-store'})

    def _own_names(self):
        port = self.server.server_address[1]
        return ('127.0.0.1:%d' % port, 'localhost:%d' % port)

    def _trusted(self, post):
        """
        Only this computer's own page may talk to the Bluetooth: the request must be addressed
        to this computer by name, and a command must come from a page this program served.
        (A web page elsewhere could otherwise send commands here through the browser.)
        """
        if self.headers.get('Host', '') not in self._own_names():
            return False
        if post and self.headers.get('Origin', '') not in tuple('http://' + n for n in self._own_names()):
            return False
        return True

    def do_HEAD(self):
        self.do_GET()

    def do_GET(self):
        path = urllib.parse.unquote(self.path.split('?', 1)[0].split('#', 1)[0])
        if path == '/ble/status':
            if not self._trusted(post=False):
                return self._json(403, {'error': 'Not allowed'})
            with self.lock:
                try:
                    connected = self.backend.connected() if self.backend else []
                except BluetoothError:
                    connected = []
            return self._json(200, {'bridge': self.backend.name if self.backend else None, 'why': self.why,
                                    'connected': connected})
        if path in ('', '/', '/web'):
            return self._send(302, b'', 'text/plain', {'Location': '/web/'})
        parts = [p for p in path.split('/') if p]
        if not parts or parts[0] not in SERVED or any(p.startswith('.') for p in parts):
            return self._send(404, b'Not found', 'text/plain')
        full = os.path.join(ROOT, *parts)
        if os.path.isdir(full):
            if not path.endswith('/'):
                return self._send(302, b'', 'text/plain', {'Location': path + '/'})
            full = os.path.join(full, 'index.html')
        real = os.path.realpath(full)
        if not any(real.startswith(os.path.realpath(os.path.join(ROOT, s)) + os.sep) for s in SERVED) or not os.path.isfile(real):
            return self._send(404, b'Not found', 'text/plain')
        with open(real, 'rb') as f:
            body = f.read()
        ctype = TYPES.get(os.path.splitext(real)[1].lower(), 'application/octet-stream')
        # The app's pages are asked for again each time, so an update shows; its data may be kept.
        cache = 'no-cache' if parts[0] == 'web' else 'max-age=3600'
        return self._send(200, body, ctype, {'Cache-Control': cache})

    def do_POST(self):
        path = self.path.split('?', 1)[0]
        if not path.startswith('/ble/'):
            return self._send(404, b'Not found', 'text/plain')
        if not self._trusted(post=True):
            return self._json(403, {'error': 'Not allowed'})
        try:
            length = int(self.headers.get('Content-Length') or 0)
        except ValueError:
            length = -1
        if length < 0 or length > 65536:
            return self._json(413, {'error': 'Too long'})
        try:
            body = json.loads(self.rfile.read(length).decode('utf-8') or '{}')
        except (ValueError, UnicodeDecodeError):
            return self._json(400, {'error': 'Not understood'})
        if not isinstance(body, dict):
            return self._json(400, {'error': 'Not understood'})
        if self.backend is None:
            return self._json(409, {'error': 'This program has no Bluetooth of its own. ' + self.why})
        ident, text = body.get('id'), body.get('text')
        try:
            with self.lock:
                if path == '/ble/scan':
                    return self._json(200, {'devices': self.backend.scan(bool(body.get('all')))})
                if not isinstance(ident, str) or not ident:
                    return self._json(400, {'error': 'Which device?'})
                if path == '/ble/connect':
                    return self._json(200, self.backend.connect(ident))
                if path == '/ble/send':
                    # A message for the lights is plain text such as "~M*l#S67,P55#": nothing else is passed on.
                    if not isinstance(text, str) or len(text) > 4000 or not re.match(r'^[\x20-\x7e]*$', text):
                        return self._json(400, {'error': 'Not a message for the lights'})
                    self.backend.send(ident, text)
                    return self._json(200, {'ok': True})
                if path == '/ble/disconnect':
                    self.backend.disconnect(ident)
                    return self._json(200, {'ok': True})
        except BluetoothError as e:
            return self._json(409, {'error': str(e)})
        return self._json(404, {'error': 'Not found'})


def find_browser():
    """A Chromium browser, which can open the app in a window of its own and has Bluetooth."""
    names = ['google-chrome', 'google-chrome-stable', 'chromium', 'chromium-browser', 'microsoft-edge',
             'microsoft-edge-stable', 'brave-browser', 'msedge', 'chrome']
    found = [shutil.which(n) for n in names]
    if os.name == 'nt':
        for base in (os.environ.get('PROGRAMFILES(X86)'), os.environ.get('PROGRAMFILES'), os.environ.get('LOCALAPPDATA')):
            if base:
                found.append(os.path.join(base, 'Microsoft', 'Edge', 'Application', 'msedge.exe'))
                found.append(os.path.join(base, 'Google', 'Chrome', 'Application', 'chrome.exe'))
    for exe in found:
        if exe and os.path.isfile(exe):
            return exe
    return None


def open_window(url, how):
    if how == 'none':
        return 'Open ' + url + ' in a browser.'
    exe = find_browser() if how == 'window' else None
    if exe:
        try:
            subprocess.Popen([exe, '--app=' + url], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            return 'Opened in a window of ' + os.path.basename(exe) + '.'
        except OSError:
            pass
    webbrowser.open(url)
    return 'Opened in your browser.'


def main():
    ap = argparse.ArgumentParser(description='Board Lights on a desktop computer: the browser version, with Bluetooth.')
    ap.add_argument('--port', type=int, default=8791,
                    help='the port on this computer (default 8791). The browser keeps favourites, sends and your '
                         'problems for the address with this port: keep to one port')
    ap.add_argument('--open', choices=('window', 'tab', 'none'), default='window',
                    help='open the app in a window of its own (default), in a browser tab, or not at all')
    ap.add_argument('--bluetooth', choices=('auto', 'bluez', 'bleak', 'browser'), default='auto',
                    help="who does the Bluetooth: this program (BlueZ on Linux, or the bleak package) or the browser "
                         "(default: this program where it can)")
    ap.add_argument('--verbose', action='store_true', help='print every request')
    args = ap.parse_args()

    if not os.path.isfile(os.path.join(ROOT, 'web', 'index.html')) or not os.path.isdir(os.path.join(ROOT, 'assets')):
        sys.exit('The folders "web" and "assets" must be beside the folder this program is in (' + ROOT + ').')

    Handler.backend, Handler.why = pick_backend(args.bluetooth)
    Handler.quiet = not args.verbose
    server = None
    for port in range(args.port, args.port + 20):
        try:
            # This computer only: nothing on the network can reach it.
            server = http.server.ThreadingHTTPServer(('127.0.0.1', port), Handler)
            break
        except OSError:
            continue
    if server is None:
        sys.exit('No free port from %d to %d.' % (args.port, args.port + 19))
    server.daemon_threads = True
    url = 'http://127.0.0.1:%d/web/' % server.server_address[1]
    print('Board Lights is at ' + url)
    if Handler.backend:
        print('Bluetooth: this program does it (' + Handler.backend.name + ').')
    else:
        print('Bluetooth: the browser does it, if it can (Chrome and Edge can). ' + Handler.why)
    print(open_window(url, args.open))
    print('Ctrl+C stops it.')
    sys.stdout.flush()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        if Handler.backend:
            try:
                Handler.backend.close()
            except Exception:       # leaving anyway
                pass
        server.server_close()


if __name__ == '__main__':
    main()
