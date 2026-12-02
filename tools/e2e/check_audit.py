"""End-to-end check of the Component Audit on a local Author that has the fixture installed (fixture.py, deploy.py).

Usage: AEM_PORT=4502 python3 check_audit.py

It switches the audit on, sets the run limit and the reading speed for testing, runs the audit on the fixture twice and checks
that the second run read only what changed and found the same. Then it changes one fixture page and checks again. It leaves
the audit, its run limit and its reading speed as it found them. Run it on an instance you do not mind changing, never on a shared one.
"""
import os
import sys
import time

from lib import Host, APPS

h = Host(int(os.environ.get('AEM_PORT', 4502)))
failures = []


def check(ok, what):
    print(('ok    ' if ok else 'FAIL  ') + what)
    if not ok:
        failures.append(what)


def counts(run_id):
    return h.run(run_id).get('counts', {})


STATUS = 'com.dept.addons.core.audit.AuditStatus'
RUNTIME = 'com.dept.addons.core.audit.AuditRuntime'
RUN_CAP = 'com.dept.addons.core.audit.AuditRunCap'
# what the instance is set to now, to be put back at the end
before = {pid: h.config(pid) for pid in (STATUS, RUNTIME, RUN_CAP)}
was_on = before[STATUS].get('enabled') in (True, 'true')
check(h.switch(True), 'the audit is on')
h.limits(runs=24, hours=1)
h.runtime(full_read_days=7)

first = h.finish(h.start())
check(first and first['state'] == 'SUCCEEDED', 'the first run succeeded: %s' % (first and first.get('message')))
volume_first = h.run(first['id']).get('volume', {})
check(not volume_first.get('incremental'), 'the first run read everything')

second = h.finish(h.start())
check(second and second['state'] == 'SUCCEEDED', 'the second run succeeded: %s' % (second and second.get('message')))
volume_second = h.run(second['id']).get('volume', {})
check(volume_second.get('incremental') is True, 'the second run read only what changed')
check(volume_second.get('indexHits', 0) < volume_first.get('indexHits', 1), 'and read fewer search results (%s against %s)' % (
    volume_second.get('indexHits'), volume_first.get('indexHits')))
check(counts(first['id']) == counts(second['id']), 'and found the same')

# a change a person makes: one more component on a page, and the page's date moves
page = '/content/%s/news/jcr:content' % APPS[0]
status, _ = h.request(page + '/root/extra', data=[('jcr:primaryType', 'nt:unstructured'),
                                                ('sling:resourceType', '%s/components/hero' % APPS[0])])
check(status in (200, 201), 'a component was added to a page (%s)' % status)
h.request(page, data=[('cq:lastModified', time.strftime('%Y-%m-%dT%H:%M:%S.000+00:00', time.gmtime())), ('cq:lastModified@TypeHint', 'Date')])
time.sleep(5)  # the index follows within seconds

third = h.finish(h.start())
check(third and third['state'] == 'SUCCEEDED', 'the third run succeeded: %s' % (third and third.get('message')))
volume_third = h.run(third['id']).get('volume', {})
check(volume_third.get('incremental') is True and volume_third.get('pagesReread', 0) >= 1, 'the changed page was read again')

# what a run that reads everything finds must be the same
h.runtime(full_read_days=0)
fourth = h.finish(h.start())
check(counts(third['id']) == counts(fourth['id']), 'a full read finds the same as the incremental one')

h.request(page + '/root/extra', data=[(':operation', 'delete')])
for pid in (RUNTIME, RUN_CAP):
    h.configure(pid, {k: str(v) for k, v in before[pid].items() if v is not None})
h.switch(was_on)
print('\n%d of the checks failed' % len(failures) if failures else '\nall checks passed')
sys.exit(1 if failures else 0)
