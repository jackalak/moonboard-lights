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

A push that fails (no internet) is tried again later by itself.

How merging works: a problem, a send and a favourite are each one line with an id and the time
it was last changed. For each id the server keeps the line changed last. Deleting marks the
line as deleted rather than removing it, so the deletion reaches the other devices too. Two
different lines changed at the same moment: the deleted one wins, else the one that sorts last
(the app uses the same rule, so all devices end up the same).

There is no password: anyone on the same network can read and add problems. Only run it on a
network you trust.
"""
import argparse, http.server, os, re, shutil, socket, socketserver, subprocess, threading, time, urllib.parse

BOARDS = {'2010', '2016', '2017', '2019', '2024', 'mini2020', 'mini2025', 'mixed'}
# section -> (file name, column of the id, column of the changed time, number of columns,
#             what the last column says when the line is deleted)
SECTIONS = {'mine': ('mine.tsv', 11, 12, 14, '1'), 'sends': ('sends_{user}.tsv', 0, 5, 7, '1'),
            'favs': ('favs_{user}.tsv', 0, 1, 3, '0')}
MAX_BODY, MAX_LINES, MAX_LINE, MAX_FILE, MAX_FILES = 4_000_000, 20000, 4000, 4_000_000, 200
busy = threading.BoundedSemaphore(8)        # requests handled at once
ID = re.compile(r'[A-Za-z0-9-]{1,64}\Z')
USER = re.compile(r'[A-Za-z0-9_-]{1,24}\Z')
lock = threading.Lock()
DAY = 86_400_000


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
    return (f[idcol], changed) if changed >= 0 else None


def incoming(line, idcol, modcol, columns):
    """Checks a line a device sent: (id, changed, line), or None."""
    p = parse(line, idcol, modcol)
    f = line.split('\t')
    # All columns must be there: a line cut short would lose the mark that says it is deleted.
    if not p or len(f) != columns or f[-1] not in ('0', '1'):
        return None
    now = int(time.time() * 1000)
    if p[1] > now + DAY:
        # A device with its clock in the future: its change is taken as made now. (Left as it
        # is, it would win every later merge.) Lines already in our files are never judged
        # by the clock: it may be this computer's that is wrong.
        f[modcol] = str(now)
        return p[0], now, '\t'.join(f)
    return p[0], p[1], line


def newer(a, b, gone):
    """Whether line a = (changed, text) replaces b: changed later, or at the same time and
    deleted, or else sorting last (as Java compares text)."""
    if a[0] != b[0]:
        return a[0] > b[0]
    if a[1] == b[1]:
        return False
    da, db = a[1].endswith('\t' + gone), b[1].endswith('\t' + gone)
    return da if da != db else a[1].encode('utf-16-be') > b[1].encode('utf-16-be')


def same_but_time(a, b, modcol):
    x, y = a.split('\t'), b.split('\t')
    return x[:modcol] == y[:modcol] and x[modcol + 1:] == y[modcol + 1:]


def merge(path, lines, idcol, modcol, columns, gone):
    """Merge lines into the file; returns (all lines, changed?)."""
    have = {}
    if os.path.exists(path):
        with open(path, 'rb') as f:
            raw = f.read()
        try:
            text = raw.decode('utf-8')
        except UnicodeDecodeError:
            # A damaged file: keep a copy, and carry on with what can be read.
            shutil.copyfile(path, path + '.bad')
            text = raw.decode('utf-8', errors='replace')
            print('damaged file, copy kept:', path + '.bad', flush=True)
        for line in text.split('\n'):
            p = parse(line, idcol, modcol)
            if p:
                have[p[0]] = (p[1], line)
    changed = False
    size = sum(len(v[1]) + 1 for v in have.values())
    # No new files once a board's folder is full (a new name makes two files).
    folder = os.path.dirname(path)
    full = not os.path.exists(path) and os.path.isdir(folder) and len(os.listdir(folder)) >= MAX_FILES
    for line in lines[:MAX_LINES]:
        p = incoming(line, idcol, modcol, columns)
        if not p:
            continue
        old = have.get(p[0])
        if old is None and (len(have) >= MAX_LINES or size + len(p[2]) > MAX_FILE or (not have and full)):
            continue
        if old is not None:
            if not newer((p[1], p[2]), old, gone):
                continue
            if p[2] is not line and same_but_time(p[2], old[1], modcol):
                continue        # the same change from the future, sent again
        size += len(p[2]) + 1 - (len(old[1]) + 1 if old else 0)
        have[p[0]] = (p[1], p[2])
        changed = True
    out = [v[1] for v in have.values()]
    if changed:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path + '.tmp', 'w', encoding='utf-8', newline='\n') as f:
            f.write('\n'.join(out) + '\n')
            f.flush()
            os.fsync(f.fileno())
        os.replace(path + '.tmp', path)
    return out, changed


class Pusher(threading.Thread):
    """Commits the data folder, if it is a git repository, a minute after the last change (at
    the latest five minutes after the first), and pushes it. What fails is tried again later,
    and at the start whatever an earlier run left behind is finished."""

    def __init__(self, data, quiet=60, longest=300, retry=300):
        super().__init__(daemon=True)
        self.data, self.quiet, self.longest, self.retry = data, quiet, longest, retry
        self.wake = threading.Condition()
        self.first = self.last = None

    def changed(self):
        with self.wake:
            self.last = time.monotonic()
            self.first = self.first or self.last
            self.wake.notify()

    def git(self, *args, timeout=60):
        return subprocess.run(['git', *args], cwd=self.data, capture_output=True, timeout=timeout,
                              env=dict(os.environ, GIT_TERMINAL_PROMPT='0'))

    def must(self, *args, timeout=60):
        r = self.git(*args, timeout=timeout)
        if r.returncode:
            raise RuntimeError('git %s: %s' % (args[0], r.stderr.decode(errors='replace').strip()[:300]))
        return r.stdout.decode(errors='replace').strip()

    def save(self):
        """One go at committing and pushing; raises if something fails."""
        index = os.path.join(self.data, '.git', 'index.lock')
        # Left by a git that was killed (power cut): it would stop every later commit.
        if os.path.exists(index) and time.time() - os.path.getmtime(index) > 300:
            os.remove(index)
        with lock:                                  # not while a file is being replaced
            self.must('add', '-A')
        if self.git('diff', '--cached', '--quiet').returncode:
            who = [] if self.git('config', 'user.email').returncode == 0 else [
                '-c', 'user.name=Board Lights backup', '-c', 'user.email=backup@localhost']
            self.must(*who, 'commit', '-q', '-m', 'Backup ' + time.strftime('%Y-%m-%d %H:%M'))
        if not self.must('remote') or self.git('rev-parse', '-q', '--verify', 'HEAD').returncode:
            return
        ahead = self.git('rev-list', '--count', '@{upstream}..HEAD')
        if ahead.returncode or ahead.stdout.strip() != b'0':
            self.must('push', '-q', '-u', 'origin', 'HEAD', timeout=120)
            print('pushed', flush=True)

    def run(self):
        wait = 0                                    # start by finishing what was left
        fails = 0
        while True:
            with self.wake:
                until = time.monotonic() + wait if wait is not None else None
                while True:
                    now = time.monotonic()
                    due = [t for t in (until, min(self.last + self.quiet, self.first + self.longest) if self.first else None)
                           if t is not None]
                    if due and min(due) <= now:
                        break
                    self.wake.wait(min(due) - now if due else None)
                self.first = self.last = None
            wait = None
            if not os.path.isdir(os.path.join(self.data, '.git')):
                continue
            try:
                self.save()
                fails = 0
            except Exception as e:
                fails += 1
                wait = min(3600, self.retry * 2 ** (fails - 1))
                print('online copy failed, next try in %d s: %s' % (wait, e), flush=True)


class Handler(http.server.BaseHTTPRequestHandler):
    server_version = 'BoardLightsBackup/1'
    data = apk = pusher = None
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
        body = self.rfile.read(size)
        if len(body) != size:
            self.reply(400, 'cut short\n')      # the device went away: it will send it again
            return
        try:
            text = body.decode('utf-8')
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
            for name, (fname, idcol, modcol, columns, gone) in SECTIONS.items():
                lines, ch = merge(os.path.join(folder, fname.format(user=user)), got.get(name, []),
                                  idcol, modcol, columns, gone)
                changed |= ch
                out.append('#' + name)
                out.extend(lines)
        if changed:
            self.pusher.changed()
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
    Handler.data, Handler.apk, Handler.pusher = a.data, a.apk, Pusher(a.data)
    Handler.pusher.start()
    threading.Thread(target=answer_broadcasts, args=(a.port,), daemon=True).start()
    print('Board Lights backup on port %d, data in %s' % (a.port, a.data), flush=True)
    Server(('', a.port), Handler).serve_forever()


if __name__ == '__main__':
    main()
