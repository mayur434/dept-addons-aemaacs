"""Author response times with and without an audit running (backlog A1: p95 within +10%).

Usage: AEM_PORT=4506 python3 check_load.py [clients ...]     (default: 1 and 4 clients)
Needs the large site of load_content.py on the Author. For each number of clients, a few requests that an author's browser makes
are repeated for a minute (baseline), then while a complete audit of the site runs, then for another minute. The audit runs with
the shipped speed and busy-server settings, and reads everything (fullReadEveryDays 0). The run limit, speed and the on/off
switch are put back at the end. Use a local instance only, and one nothing else is loading.
"""
import os
import statistics
import sys
import threading
import time

from lib import Host

APP = 'dept-audit-load'
URLS = ['/content/%s/s1/p1.html?wcmmode=disabled' % APP, '/content/%s/s1/p1/jcr:content.2.json' % APP,
        '/bin/querybuilder.json?path=/content/%s&type=cq:Page&p.limit=20' % APP, '/libs/granite/core/content/login.html',
        '/content/%s.1.json' % APP]
STATUS = 'com.dept.addons.core.audit.AuditStatus'
RUNTIME = 'com.dept.addons.core.audit.AuditRuntime'
RUN_CAP = 'com.dept.addons.core.audit.AuditRunCap'
SHIPPED = {'maxRunMinutes': '120', 'maxReadsPerSecond': '500', 'maxLoadPercent': '90', 'maxHeapPercent': '85', 'pauseSeconds': '5',
           'heapPatienceSeconds': '300', 'fullReadEveryDays': '0'}

h = Host(int(os.environ.get('AEM_PORT', 4506)))
clients = [int(a) for a in sys.argv[1:]] or [1, 4]
samples = []  # (time, url, milliseconds, status)
lock = threading.Lock()
stop = threading.Event()


def worker():
    while not stop.is_set():
        for url in URLS:
            started = time.time()
            status, _ = h.request(url, timeout=60)
            with lock:
                samples.append((started, url, (time.time() - started) * 1000, status))
            time.sleep(0.2)


def p95(values):
    return sorted(values)[max(0, int(round(0.95 * len(values))) - 1)]


def window(start, end):
    with lock:
        return [s for s in samples if start <= s[0] < end]


before = {pid: h.config(pid) for pid in (STATUS, RUNTIME, RUN_CAP)}
was_on = before[STATUS].get('enabled') in (True, 'true')
verdicts = []
try:
    assert h.switch(True), 'the audit cannot be switched on'
    h.limits(runs=24, hours=1)
    h.configure(RUNTIME, SHIPPED)
    time.sleep(3)
    for count in clients:
        del samples[:]
        stop.clear()
        threads = [threading.Thread(target=worker, daemon=True) for _ in range(count)]
        for t in threads:
            t.start()
        time.sleep(20)
        a0 = time.time()
        time.sleep(60)
        a1 = time.time()
        status, body = h.post('start', [('focus', 'complete'), ('when', 'now'), ('project', APP), ('contentRoot', '/content/' + APP)])
        assert status == 202, (status, body)
        run_id = body['runId']
        d0 = time.time()
        run = h.wait(run_id, 1800)
        d1 = time.time()
        time.sleep(1)
        b0 = time.time()
        time.sleep(60)
        b1 = time.time()
        stop.set()
        for t in threads:
            t.join(timeout=70)
        assert run and run['state'] == 'SUCCEEDED', run
        volume = h.run(run_id).get('volume', {})
        base = window(a0, a1) + window(b0, b1)
        during = window(d0, d1)
        print('\n%d client(s): the audit took %.0f s (%s pages, %s search results, %s pauses, %.0f s paused)' % (
            count, d1 - d0, volume.get('pages'), volume.get('indexHits'), volume.get('pauses'), volume.get('millisPaused', 0) / 1000))
        for url in URLS:
            b = [s[2] for s in base if s[1] == url]
            d = [s[2] for s in during if s[1] == url]
            if b and d:
                print('  %-62s median %5.0f -> %5.0f ms   p95 %5.0f -> %5.0f ms   (n=%d/%d)' % (
                    url[:62], statistics.median(b), statistics.median(d), p95(b), p95(d), len(b), len(d)))
        all_base = [s[2] for s in base]
        all_during = [s[2] for s in during]
        first, second = [s[2] for s in window(a0, a1)], [s[2] for s in window(b0, b1)]
        ratio = p95(all_during) / p95(all_base)
        print('  all requests: p95 %.0f ms without the audit (%.0f before, %.0f after), %.0f ms during it: %+.0f%%' % (
            p95(all_base), p95(first), p95(second), p95(all_during), (ratio - 1) * 100))
        print('  medians: %.0f ms without, %.0f ms during; failed requests: %d without, %d during' % (
            statistics.median(all_base), statistics.median(all_during), len([s for s in base if s[3] >= 400]),
            len([s for s in during if s[3] >= 400])))
        verdicts.append((count, ratio))
        h.limits(runs=24, hours=1)
finally:
    stop.set()
    for pid in (RUNTIME, RUN_CAP):
        h.configure(pid, {k: str(v) for k, v in before[pid].items() if v is not None})
    h.switch(was_on)

print()
for count, ratio in verdicts:
    print('%d client(s): p95 %+.0f%% while the audit runs: %s' % (count, (ratio - 1) * 100, 'within +10%' if ratio <= 1.10 else 'OVER +10%'))
sys.exit(0 if all(r <= 1.10 for _, r in verdicts) else 1)
