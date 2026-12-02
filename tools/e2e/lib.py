"""Helpers for the end-to-end checks against a local Author.

In a check script: from lib import *; h = Host(int(os.environ.get('AEM_PORT', 4502))). The user and password come from AEM_USER and
AEM_PASSWORD (admin and admin when not set). Only for a local instance: it changes OSGi configuration and the run limit."""
import base64
import gzip
import io
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
import os

APPS = ('dept-audit-fixture', 'dept-audit-fixture-two')



class Host:
    def __init__(self, port, user=None, password=None):
        user = user or os.environ.get('AEM_USER', 'admin')
        password = password or os.environ.get('AEM_PASSWORD', 'admin')
        self.port = port
        self.base = 'http://localhost:%d' % port
        self.auth = 'Basic ' + base64.b64encode(('%s:%s' % (user, password)).encode()).decode()
        self.api = '/apps/dept-addons/consoles/audit-api'

    def request(self, path, data=None, headers=None, timeout=60, follow=True):
        """(status, bytes). data: list of pairs or dict -> form POST; bytes -> raw body."""
        body = data
        headers = dict(headers or {})
        headers['Authorization'] = self.auth
        if isinstance(data, (dict, list)):
            body = urllib.parse.urlencode(data, doseq=True).encode()
            headers['Content-Type'] = 'application/x-www-form-urlencoded; charset=utf-8'
        req = urllib.request.Request(self.base + path, data=body, headers=headers)

        class NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, *args):
                return None
        opener = urllib.request.build_opener() if follow else urllib.request.build_opener(NoRedirect)
        try:
            with opener.open(req, timeout=timeout) as response:
                return response.status, response.read()
        except urllib.error.HTTPError as e:
            return e.code, e.read()

    def json(self, path, **kw):
        status, body = self.request(path, **kw)
        try:
            return status, json.loads(body.decode('utf-8'))
        except ValueError:
            return status, {'raw': body[:400].decode('utf-8', 'replace')}

    def get(self, name, **params):
        query = ('?' + urllib.parse.urlencode(params, doseq=True)) if params else ''
        return self.json('%s.%s.json%s' % (self.api, name, query))

    def post(self, name, data):
        return self.json('%s.%s.json' % (self.api, name), data=data)

    def configure(self, pid, properties, factory=None):
        data = [('apply', 'true'), ('action', 'ajaxConfigManager'), ('propertylist', ','.join(properties))]
        for key, value in properties.items():
            if isinstance(value, list):
                data += [(key, v) for v in value] or [(key, '')]
            else:
                data.append((key, value))
        return self.request('/system/console/configMgr/' + pid, data=data, follow=False)[0]

    def config(self, pid):
        status, body = self.json('/system/console/configMgr/%s.json' % pid)
        return {k: (v.get('value') if 'value' in v else v.get('values')) for k, v in body[0]['properties'].items()}

    def switch(self, on):
        self.configure('com.dept.addons.core.audit.AuditStatus', {'enabled': 'true' if on else 'false'})
        for _ in range(60):
            status, body = self.get('context')
            if status == 200 and body.get('enabled') is on:
                return True
            time.sleep(1)
        return False

    def limits(self, runs=24, hours=1, reset=True):
        self.configure('com.dept.addons.core.audit.AuditRunCap', {'maxRuns': str(runs), 'windowHours': str(hours)})
        time.sleep(3)
        gate = self.json('/var/dept-addons/audit/gate.json')[1] if reset else {}
        for k, v in gate.items():
            if isinstance(v, list) and v and '@' in str(v[0]):
                self.request('/var/dept-addons/audit/gate', data=[(k + '@Delete', '')])

    def runtime(self, reads=500, full_read_days=7):
        self.configure('com.dept.addons.core.audit.AuditRuntime', {
            'maxRunMinutes': '120', 'maxReadsPerSecond': str(reads), 'maxLoadPercent': '1000', 'maxHeapPercent': '95',
            'pauseSeconds': '1', 'heapPatienceSeconds': '300', 'fullReadEveryDays': str(full_read_days)})
        time.sleep(3)

    def runs(self):
        return self.get('runs')[1].get('runs', [])

    def run(self, run_id):
        status, body = self.get('run', runId=run_id)
        return body.get('run', body)

    def state(self, run_id):
        for r in self.runs():
            if r['id'] == run_id:
                return r
        return None

    def wait(self, run_id, seconds=300, states=('SUCCEEDED', 'FAILED', 'STOPPED', 'REJECTED')):
        end = time.time() + seconds
        r = None
        while time.time() < end:
            r = self.state(run_id)
            if r and r['state'] in states:
                return r
            time.sleep(2)
        return r

    def start(self, focus='complete', projects=APPS, extra=(), roots=True):
        data = [('focus', focus), ('when', 'now')]
        for p in projects:
            data += [('project', p), ('contentRoot', '/content/' + p)]
        data += [('experienceFragmentRoot', '/content/experience-fragments/dept-audit-fixture'), ('includeExperienceFragments', 'true')]
        return self.post('start', data + list(extra))

    def finish(self, response, seconds=300):
        status, body = response
        assert status == 202, (status, body)
        return self.wait(body['runId'], seconds)

    def stored(self, run_id, name):
        status, body = self.request('/var/dept-addons/audit/runs/%s/%s' % (run_id, name))
        assert status == 200, (status, name)
        return body

    def analysis(self, run_id):
        return json.loads(gzip.decompress(self.stored(run_id, 'analysis.json.gz')).decode('utf-8'))

    def summary(self, run_id):
        return json.loads(gzip.decompress(self.stored(run_id, 'summary.json.gz')).decode('utf-8'))

    def children(self, path):
        status, body = self.json(path + '.1.json')
        return [k for k, v in body.items() if isinstance(v, dict)] if status == 200 else []

    def delete(self, path):
        return self.request(path, data=[(':operation', 'delete')])[0]

    def upload(self, zip_path):
        boundary = uuid.uuid4().hex
        content = open(zip_path, 'rb').read()
        body = io.BytesIO()
        body.write(('--%s\r\nContent-Disposition: form-data; name="package"; filename="p.zip"\r\nContent-Type: application/zip\r\n\r\n' % boundary).encode())
        body.write(content)
        body.write(('\r\n--%s\r\nContent-Disposition: form-data; name="force"\r\n\r\ntrue\r\n--%s--\r\n' % (boundary, boundary)).encode())
        status, out = self.json('/crx/packmgr/service/.json/?cmd=upload', data=body.getvalue(),
                                headers={'Content-Type': 'multipart/form-data; boundary=' + boundary}, timeout=180)
        assert out.get('success'), out
        return out['path']

    def install(self, zip_path):
        path = self.upload(zip_path)
        status, out = self.json('/crx/packmgr/service/.json%s?cmd=install' % urllib.parse.quote(path), data=[], timeout=180)
        assert out.get('success'), out
        return path


def inbox(h):
    """Every Inbox task of the audit: run id -> list of (assignee, title)."""
    tree = h.json('/var/taskmanagement/tasks.-1.json', timeout=120)[1]
    found = {}
    def walk(node, path=''):
        if not isinstance(node, dict):
            return
        if 'taskTypeName' in node or 'assignee' in node:
            if str(node.get('name', '')).startswith('Component Audit'):
                found.setdefault(path, []).append((node.get('assignee'), node.get('name'), str(node.get('description')), path))
            return
        for k, v in node.items():
            walk(v, path + '/' + k)
    walk(tree)
    return [x for rows in found.values() for x in rows]


def new_tasks(h, before, wait=8):
    """The Inbox tasks of the audit that appeared since 'before' (a list from inbox())."""
    time.sleep(wait)
    seen = list(before)
    out = []
    for task in inbox(h):
        if task in seen:
            seen.remove(task)
        else:
            out.append(task)
    return out


class Report:
    def __init__(self, port, group):
        self.port, self.group, self.failed = port, group, 0
        self.file = open(E2E + '/results.tsv', 'a')

    def check(self, name, ok, detail=''):
        mark = 'PASS' if ok else 'FAIL'
        self.failed += 0 if ok else 1
        print('%s  [%s] %s%s' % (mark, NAMES.get(self.port, self.port), name, '' if ok and not detail else '  -- ' + str(detail)[:400]))
        self.file.write('%s\t%s\t%s\t%s\t%s\n' % (self.port, self.group, mark, name, str(detail)[:200].replace('\n', ' ')))
        self.file.flush()
        return ok

    def end(self):
        print('== %s on %s: %s' % (self.group, NAMES.get(self.port, self.port), 'all passed' if not self.failed else '%d FAILED' % self.failed))
