"""Installs a package through Package Manager, as a person would, and checks the result.

Usage: python3 deploy.py <package.zip> <http://localhost:4502> [more hosts]. Set AEM_USER and AEM_PASSWORD if they are not admin."""
import base64, html, json, os, re, sys, time, urllib.error, urllib.parse, urllib.request, uuid

AUTH = 'Basic ' + base64.b64encode(('%s:%s' % (os.environ.get('AEM_USER', 'admin'), os.environ.get('AEM_PASSWORD', 'admin'))).encode()).decode()
PKG = sys.argv[1]

def call(host, path, data=None, ctype=None):
    req = urllib.request.Request(host + path, data=data, headers={'Authorization': AUTH, 'Referer': host})
    if ctype: req.add_header('Content-Type', ctype)
    try:
        with urllib.request.urlopen(req, timeout=180) as r: return r.status, r.read().decode('utf-8', 'replace')
    except urllib.error.HTTPError as e: return e.code, e.read().decode('utf-8', 'replace')
    except Exception as e: return 0, str(e)

def get(host, path):
    s, b = call(host, path)
    try: return s, json.loads(b)
    except ValueError: return s, None

for host in sys.argv[2:]:
    print('====', host)
    started = time.time()
    b = uuid.uuid4().hex; data = open(PKG, 'rb').read()
    body = (('--%s\r\nContent-Disposition: form-data; name="package"; filename="%s"\r\nContent-Type: application/zip\r\n\r\n' % (b, PKG)).encode()
            + data + ('\r\n--%s\r\nContent-Disposition: form-data; name="force"\r\n\r\ntrue\r\n--%s--\r\n' % (b, b)).encode())
    s, r = call(host, '/crx/packmgr/service/.json/?cmd=upload', body, 'multipart/form-data; boundary=' + b)
    path = json.loads(r)['path']; print('  upload:', json.loads(r).get('success'), path)
    s, r = call(host, '/crx/packmgr/service/console.html' + urllib.parse.quote(path) + '?cmd=install', b'')
    text = html.unescape(re.sub(r'<[^>]+>', ' ', r))
    print('  install:', 'errors' if re.search(r'ConstraintViolation|OakConstraint', text) else 'no constraint errors',
          '|', ' '.join(re.findall(r'Package installed[^\n]*', text)[-1:]))
    while time.time() - started < 240:
        s, nav = get(host, '/apps/cq/core/content/nav/tools/dept-addons.json')
        s2, bundle = get(host, '/system/console/bundles/dept-addons.core.json')
        state = bundle['data'][0]['state'] if bundle else None
        if nav and nav.get('jcr:primaryType') == 'sling:Folder' and state == 'Active': break
        time.sleep(3)
    print('  menu entry type:', nav and nav.get('jcr:primaryType'), '| bundle:', state, '| after %ds' % (time.time() - started))
    for sub in ('ui.apps', 'ui.config', 'ui.content'):
        while True:
            s, d = get(host, '/etc/packages/com.dept.addons/dept-addons.%s-0.1.0-SNAPSHOT.zip/jcr:content/vlt:definition.json' % sub)
            if d and d.get('lastUnpacked') or time.time() - started > 240: break
            time.sleep(3)
        print('  %-11s installed: %s' % (sub, d.get('lastUnpacked') if d else 'NOT INSTALLED'))
    s, comps = get(host, '/system/console/components.json')
    if comps:
        mine = [c for c in comps['data'] if 'dept' in c['name'].lower()]
        print('  components: %d, unsatisfied or failed: %s' % (len(mine),
              [c['name'].rsplit('.', 1)[-1] for c in mine if c['state'] not in ('active', 'satisfied', 'no config')] or 'none'))
