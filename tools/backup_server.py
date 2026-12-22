#!/usr/bin/env python3
"""Board Lights backup server: keeps everyone's own problems, sends and favourites in one
folder on a computer at home, so every phone and tablet has the same list and nothing is
lost with a phone.

  python3 tools/backup_server.py --data ~/boardlights-backup [--port 8765] [--apk BoardLights.apk]

The app finds the server by itself on the home network (it shouts on UDP port 8765 and the
server answers), or you type the computer's address into the app's Backup screen.

Online copy: if the data folder is a git repository with a remote, every change is committed
and pushed a minute later. A private GitHub repository is free:

  cd ~/boardlights-backup && git init -b main && git remote add origin <your private repo>

How merging works: a problem, a send and a favourite are each one line with an id and the time
it was last changed. For each id the server keeps the line changed last. Deleting marks the
line as deleted rather than removing it, so the deletion reaches the other devices too.

There is no password: anyone on the same network can read and add problems. Only run it on a
network you trust.
"""
import argparse, http.server, os, re, socket, socketserver, subprocess, threading, time, urllib.parse

BOARDS = {'2010', '2016', '2017', '2019', '2024', 'mini2020', 'mini2025', 'mixed'}
# section -> (file name, column of the id, column of the changed time, per user?)
SECTIONS = {'mine': ('mine.tsv', 11, 12, False), 'sends': ('sends_{user}.tsv', 0, 5, True),
            'favs': ('favs_{user}.tsv', 0, 1, True)}
MAX_BODY, MAX_LINES, MAX_LINE, MAX_FILE, MAX_FILES = 4_000_000, 20000, 4000, 4_000_000, 200
busy = threading.BoundedSemaphore(8)        # requests handled at once
ID = re.compile(r'^[A-Za-z0-9-]{1,64}$')
USER = re.compile(r'^[A-Za-z0-9_-]{1,24}$')
lock = threading.Lock()
push_timer = None


def parse(line, idcol, modcol):
    """(id, changed) of a line, or None if it isn't a good line."""
    if len(line) > MAX_LINE or any(ord(ch) < 32 and ch != '\t' for ch in line):
        return None
    f = line.split('\t')
    if len(f) <= max(idcol, modcol) or len(f) > 24 or not ID.match(f[idcol]):
        return None
    try:
        changed = int(f[modcol])
    except ValueError:
        return None
    # A time from the future would win every later merge; a day covers a badly set clock.
    if changed < 0 or changed > time.time() * 1000 + 86_400_000:
        return None
    return f[idcol], changed


def merge(path, lines, idcol, modcol):
    """Merge lines into the file; returns (all lines, changed?)."""
    have = {}
    if os.path.exists(path):
        with open(path, encoding='utf-8') as f:
            for line in f:
                p = parse(line.rstrip('\n'), idcol, modcol)
                if p:
                    have[p[0]] = (p[1], line.rstrip('\n'))
    changed = False
    size = sum(len(v[1]) + 1 for v in have.values())
    # No new files once a board's folder is full (a new name makes two files).
    folder = os.path.dirname(path)
    full = not os.path.exists(path) and os.path.isdir(folder) and len(os.listdir(folder)) >= MAX_FILES
    for line in lines[:MAX_LINES]:
        p = parse(line, idcol, modcol)
        if not p:
            continue
        old = have.get(p[0])
        if old is None or p[1] > old[0]:
            if old is None and (len(have) >= MAX_LINES or size + len(line) > MAX_FILE or (not have and full)):
                continue
            size += len(line) + 1 - (len(old[1]) + 1 if old else 0)
            have[p[0]] = (p[1], line)
            changed = True
    out = [v[1] for v in have.values()]
    if changed:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path + '.tmp', 'w', encoding='utf-8') as f:
            f.write('\n'.join(out) + '\n')
        os.replace(path + '.tmp', path)
    return out, changed


def push_soon(data):
    """Commit and push the data folder a minute after the last change, if it is a git repository."""
    global push_timer
    if not os.path.isdir(os.path.join(data, '.git')):
        return

    def run():
        with lock:
            try:
                subprocess.run(['git', 'add', '-A'], cwd=data, check=True, capture_output=True, timeout=60)
                if subprocess.run(['git', 'diff', '--cached', '--quiet'], cwd=data, timeout=60).returncode == 0:
                    return
                subprocess.run(['git', 'commit', '-q', '-m', 'Backup ' + time.strftime('%Y-%m-%d %H:%M')],
                               cwd=data, check=True, capture_output=True, timeout=60)
            except Exception as e:
                print('commit failed:', e, flush=True)
                return
        try:
            r = subprocess.run(['git', 'push', '-q'], cwd=data, capture_output=True, timeout=120)
            print('pushed' if r.returncode == 0 else 'push failed: ' + r.stderr.decode(errors='replace')[:300], flush=True)
        except Exception as e:
            print('push failed:', e, flush=True)

    if push_timer:
        push_timer.cancel()
    push_timer = threading.Timer(60, run)
    push_timer.daemon = True
    push_timer.start()


class Handler(http.server.BaseHTTPRequestHandler):
    server_version = 'BoardLightsBackup/1'
    data = apk = None
    timeout = 20        # a phone that goes quiet mid-request doesn't hold a thread for ever

    def log_message(self, fmt, *args):
        print(self.address_string(), fmt % args, flush=True)

    def reply(self, code, body, kind='text/plain; charset=utf-8'):
        b = body if isinstance(body, bytes) else body.encode('utf-8')
        self.send_response(code)
        self.send_header('Content-Type', kind)
        self.send_header('Content-Length', str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        path = urllib.parse.urlparse(self.path).path
        if path == '/ping':
            self.reply(200, 'boardlights-backup 1\n')
        elif path == '/BoardLights.apk' and self.apk and os.path.exists(self.apk):
            with open(self.apk, 'rb') as f:
                self.reply(200, f.read(), 'application/vnd.android.package-archive')
        else:
            self.reply(404, 'not here\n')

    def do_POST(self):
        u = urllib.parse.urlparse(self.path)
        m = re.match(r'^/sync/([a-z0-9]+)$', u.path)
        user = urllib.parse.parse_qs(u.query).get('user', [''])[0]
        try:
            size = int(self.headers.get('Content-Length', '0'))
        except ValueError:
            size = -1
        if not m or m.group(1) not in BOARDS or not USER.match(user) or size < 0 or size > MAX_BODY:
            self.reply(400, 'bad request\n')
            return
        if not busy.acquire(blocking=False):
            self.reply(503, 'busy\n')
            return
        try:
            self.sync(m.group(1), user, size)
        finally:
            busy.release()

    def sync(self, board, user, size):
        try:
            text = self.rfile.read(size).decode('utf-8')
        except UnicodeDecodeError:
            self.reply(400, 'bad text\n')
            return
        got, cur = {}, None
        for line in text.split('\n'):
            line = line.rstrip('\r')
            # Only these exact lines are markers: a problem's name may start with '#'.
            if line.startswith('#') and line[1:] in SECTIONS:
                cur = got.setdefault(line[1:], [])
            elif cur is not None and line:
                cur.append(line)
        folder = os.path.join(self.data, board)
        out, changed = [], False
        with lock:
            for name, (fname, idcol, modcol, per_user) in SECTIONS.items():
                lines, ch = merge(os.path.join(folder, fname.format(user=user)), got.get(name, []), idcol, modcol)
                changed |= ch
                out.append('#' + name)
                out.extend(lines)
        if changed:
            push_soon(self.data)
        self.reply(200, '\n'.join(out) + '\n')


class Server(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


def answer_broadcasts(port):
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    s.bind(('', port))
    while True:
        try:
            msg, addr = s.recvfrom(256)
            if msg.strip() == b'boardlights-backup?':
                s.sendto(b'boardlights-backup %d' % port, addr)
        except OSError:
            time.sleep(1)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--data', default=os.path.expanduser('~/boardlights-backup'))
    ap.add_argument('--port', type=int, default=8765)
    ap.add_argument('--apk', help='an APK to offer at /BoardLights.apk')
    a = ap.parse_args()
    os.makedirs(a.data, exist_ok=True)
    Handler.data, Handler.apk = a.data, a.apk
    threading.Thread(target=answer_broadcasts, args=(a.port,), daemon=True).start()
    print('Board Lights backup on port %d, data in %s' % (a.port, a.data), flush=True)
    Server(('', a.port), Handler).serve_forever()


if __name__ == '__main__':
    main()
