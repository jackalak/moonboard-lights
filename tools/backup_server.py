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

The wall, live: the server also keeps what was lit on the wall last and by whom, and a queue of
problems to climb next that every device at the wall shares (GET and POST /wall). And beta
videos: a device sends a video of a problem and the others can fetch it (/videos, /video).
These are kept in the media folder (--media, by default next to the data folder with "-media"
added), which is not part of the online copy: videos are far too big for it.

There is no password: anyone on the same network can read and add problems. Only run it on a
network you trust.
"""
import argparse, http.server, os, re, shutil, socket, socketserver, subprocess, threading, time, urllib.parse

BOARDS = {'2010', '2016', '2017', '2019', '2024', 'mini2020', 'mini2025', 'mixed'}
# section -> (file name, column of the id, column of the changed time, number of columns,
#             what the last column says when the line is deleted)
SECTIONS = {'mine': ('mine.tsv', 11, 12, 14, '1'), 'sends': ('sends_{user}.tsv', 0, 5, 7, '1'),
            'favs': ('favs_{user}.tsv', 0, 1, 3, '0'),
            # a problem on one of a user's own lists: id, changed, list, place in it, problem, name, grade, on it
            'lists': ('lists_{user}.tsv', 0, 1, 8, '0')}
MAX_BODY, MAX_LINES, MAX_LINE, MAX_FILE, MAX_FILES = 4_000_000, 20000, 4000, 4_000_000, 200
busy = threading.BoundedSemaphore(8)        # requests handled at once
ID = re.compile(r'[A-Za-z0-9-]{1,64}\Z')
USER = re.compile(r'[A-Za-z0-9_-]{1,24}\Z')
lock = threading.Lock()
DAY = 86_400_000
VIDEO = re.compile(r'[0-9a-f]{1,16}_[0-9]{10,14}_[A-Za-z0-9_-]{1,30}\.mp4\Z')
MAX_VIDEO, MAX_VIDEOS = 400_000_000, 2000       # one video; videos kept for one board
QUEUE_MOST, LIT_KEPT, MAX_PROBLEM = 50, 20, 3000


def now_ms():
    return int(time.time() * 1000)


class Wall:
    """What is lit on the wall, and the queue of problems to climb next, shared by every device.

    A line is: kind (lit or queue), id, time, user, board, gym (0 or 1), then the problem as the
    app writes it (empty for "lights off"). The newest lit line comes first."""

    def __init__(self, path):
        self.path, self.lock = path, threading.Lock()
        self.lit, self.queue, self.version, self.next_id = [], [], 1, 1
        try:
            with open(path, encoding='utf-8') as f:
                for line in f.read().split('\n'):
                    e = line.split('\t', 6)
                    if len(e) == 7 and e[0] in ('lit', 'queue') and e[1].isdigit():
                        (self.lit if e[0] == 'lit' else self.queue).append(e)
                        self.next_id = max(self.next_id, int(e[1]) + 1)
        except OSError:
            pass
        # Never the same number as before a restart, so a device asks for the lot again.
        self.version = now_ms() % 1_000_000_000

    @staticmethod
    def good(text):
        return len(text) <= MAX_PROBLEM and not any(ord(ch) < 32 and ch != '\t' for ch in text)

    def change(self, user, ops):
        """Carries out the lines a device sent; returns whether anything changed."""
        changed = False
        with self.lock:
            for op in ops[:100]:
                f = op.split('\t', 3)
                if f[0] in ('lit', 'add') and len(f) == 4 and f[1] in BOARDS and f[2] in ('0', '1') and self.good(f[3]):
                    if f[0] == 'add' and (not f[3] or len(f[3].split('\t')) < 9 or len(self.queue) >= QUEUE_MOST
                                          or any(e[4] == f[1] and e[6] == f[3] for e in self.queue)):
                        continue
                    e = ['lit' if f[0] == 'lit' else 'queue', str(self.next_id), str(now_ms()), user, f[1], f[2], f[3]]
                    self.next_id += 1
                    if f[0] == 'lit':
                        self.lit = [e] + self.lit[:LIT_KEPT - 1]
                    else:
                        self.queue.append(e)
                    changed = True
                elif f[0] == 'remove' and len(f) == 2:
                    left = [e for e in self.queue if e[1] != f[1]]
                    changed |= len(left) != len(self.queue)
                    self.queue = left
                elif f[0] == 'clear' and self.queue:
                    self.queue, changed = [], True
            if changed:
                self.version += 1
                try:
                    os.makedirs(os.path.dirname(self.path), exist_ok=True)
                    with open(self.path + '.tmp', 'w', encoding='utf-8', newline='\n') as out:
                        out.write('\n'.join('\t'.join(e) for e in self.lit + self.queue) + '\n')
                    os.replace(self.path + '.tmp', self.path)
                except OSError as err:
                    print('wall not saved:', err, flush=True)
        return changed

    def text(self, have=None):
        with self.lock:
            if have == self.version:
                return 'same %d\n' % now_ms()
            return 'wall %d %d\n' % (self.version, now_ms()) + ''.join('\t'.join(e) + '\n' for e in self.lit + self.queue)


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
    data = apk = pusher = media = wall = None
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
            self.reply(200, 'boardlights-backup 2\n')
        elif path == '/wall':
            v = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query).get('v', [''])[0]
            self.reply(200, self.wall.text(int(v) if v.isdigit() else None))
        elif re.match(r'^/videos/[a-z0-9]+$', path) and path[8:] in BOARDS:
            self.reply(200, ''.join('%s\t%d\n' % v for v in self.videos(path[8:])))
        elif re.match(r'^/video/[a-z0-9]+/[^/]+$', path):
            _, _, board, name = path.split('/')
            f = os.path.join(self.media, 'video', board, name)
            if board not in BOARDS or not VIDEO.match(name) or not os.path.isfile(f):
                self.reply(404, 'not here\n')
                return
            self.send_response(200)
            self.send_header('Content-Type', 'video/mp4')
            self.send_header('Content-Length', str(os.path.getsize(f)))
            self.end_headers()
            with open(f, 'rb') as src:
                shutil.copyfileobj(src, self.wfile, 256 * 1024)
        elif path == '/BoardLights.apk' and self.apk and os.path.exists(self.apk):
            with open(self.apk, 'rb') as f:
                self.reply(200, f.read(), 'application/vnd.android.package-archive')
        else:
            self.reply(404, 'not here\n')

    def videos(self, board):
        """(file name, size) of each video kept for a board."""
        folder = os.path.join(self.media, 'video', board)
        try:
            return sorted((n, os.path.getsize(os.path.join(folder, n))) for n in os.listdir(folder) if VIDEO.match(n))
        except OSError:
            return []

    def take_video(self, board, name, size):
        folder = os.path.join(self.media, 'video', board)
        target = os.path.join(folder, name)
        os.makedirs(self.media, exist_ok=True)
        full = len(self.videos(board)) >= MAX_VIDEOS or shutil.disk_usage(self.media).free < size + 2_000_000_000
        if os.path.exists(target) or full:
            # The upload is read to its end first, or the device sees a broken connection instead of the answer.
            left = size
            while left > 0:
                part = self.rfile.read(min(left, 256 * 1024))
                if not part:
                    break
                left -= len(part)
            if os.path.exists(target):
                self.reply(200, 'have it\n')   # sent before; the answer got lost
            else:
                self.reply(507, 'full\n')
            return
        os.makedirs(folder, exist_ok=True)
        tmp = '%s.%d.part' % (target, threading.get_ident())
        left = size
        try:
            with open(tmp, 'wb') as out:
                while left > 0:
                    part = self.rfile.read(min(left, 256 * 1024))
                    if not part:
                        break
                    out.write(part)
                    left -= len(part)
            if left:
                self.reply(400, 'cut short\n')
                return
            os.replace(tmp, target)
            print('video kept:', board, name, size, flush=True)
            self.reply(200, 'kept\n')
        finally:
            if os.path.exists(tmp):
                os.remove(tmp)

    def do_POST(self):
        u = urllib.parse.urlparse(self.path)
        m = re.match(r'^/sync/([a-z0-9]+)$', u.path)
        user = urllib.parse.parse_qs(u.query).get('user', [''])[0]
        try:
            size = int(self.headers.get('Content-Length', '0'))
        except ValueError:
            size = -1
        v = re.match(r'^/(video|video-delete)/([a-z0-9]+)/([^/]+)$', u.path)
        if u.path == '/wall' or v:
            if not busy.acquire(blocking=False):
                self.reply(503, 'busy\n')
                return
            try:
                if v and (v.group(2) not in BOARDS or not VIDEO.match(v.group(3))):
                    self.reply(400, 'bad request\n')
                elif v and v.group(1) == 'video':
                    if 0 < size <= MAX_VIDEO:
                        self.take_video(v.group(2), v.group(3), size)
                    else:
                        self.reply(413 if size > MAX_VIDEO else 400, 'too big\n' if size > MAX_VIDEO else 'bad request\n')
                elif v:
                    # Only the one who made a video takes it away (its name ends in theirs).
                    f = os.path.join(self.media, 'video', v.group(2), v.group(3))
                    if v.group(3)[:-4].split('_', 2)[2] != user:
                        self.reply(403, 'not yours\n')
                    else:
                        if os.path.isfile(f):
                            os.remove(f)
                        self.reply(200, 'gone\n')
                elif not USER.match(user) or size < 0 or size > 200_000:
                    self.reply(400, 'bad request\n')
                else:
                    body = self.rfile.read(size)
                    try:
                        ops = [line.rstrip('\r') for line in body.decode('utf-8').split('\n') if line.strip()]
                    except UnicodeDecodeError:
                        ops = None
                    if ops is None or len(body) != size:
                        self.reply(400, 'bad text\n')
                    else:
                        self.wall.change(user, ops)
                        self.reply(200, self.wall.text())
            finally:
                busy.release()
            return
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
    ap.add_argument('--media', help='folder for the videos and the queue (default: the data folder with -media added)')
    a = ap.parse_args()
    os.makedirs(a.data, exist_ok=True)
    Handler.media = a.media or os.path.abspath(a.data).rstrip('/') + '-media'
    os.makedirs(Handler.media, exist_ok=True)
    Handler.wall = Wall(os.path.join(Handler.media, 'wall.tsv'))
    Handler.data, Handler.apk, Handler.pusher = a.data, a.apk, Pusher(a.data)
    Handler.pusher.start()
    threading.Thread(target=answer_broadcasts, args=(a.port,), daemon=True).start()
    print('Board Lights backup on port %d, data in %s' % (a.port, a.data), flush=True)
    Server(('', a.port), Handler).serve_forever()


if __name__ == '__main__':
    main()
