"""Builds a large invented site as a content package, load-site-1.zip, for the load test (check_load.py).

Usage: python3 load_content.py <folder> [pages]     (6000 pages by default, 100 to a section, about 18 nodes a page)
The project is dept-audit-load: ten components, a page and a container component, and the pages under /content/dept-audit-load.
Nothing in it comes from a client. Remove it afterwards: delete /content/dept-audit-load, /apps/dept-audit-load and the package.
"""
import os
import shutil
import sys
import zipfile
from xml.sax.saxutils import quoteattr

root = sys.argv[1]
pages = int(sys.argv[2]) if len(sys.argv) > 2 else 6000
APP = 'dept-audit-load'
NS = ('xmlns:jcr="http://www.jcp.org/jcr/1.0" xmlns:nt="http://www.jcp.org/jcr/nt/1.0" xmlns:cq="http://www.day.com/jcr/cq/1.0" '
      'xmlns:sling="http://sling.apache.org/jcr/sling/1.0"')
pkg = os.path.join(root, 'pkg')
shutil.rmtree(pkg, ignore_errors=True)
jcr = os.path.join(pkg, 'jcr_root')


def write(path, body):
    d = os.path.join(jcr, path)
    os.makedirs(d, exist_ok=True)
    with open(os.path.join(d, '.content.xml'), 'w') as f:
        f.write('<?xml version="1.0" encoding="UTF-8"?>\n<jcr:root %s %s</jcr:root>\n' % (NS, body))


def attrs(**p):
    return ' '.join('%s=%s' % (k.replace('_', ':', 1) if k.startswith(('jcr_', 'sling_', 'cq_')) else k, quoteattr(v)) for k, v in p.items())


write('apps/%s' % APP, 'jcr:primaryType="nt:folder">')
write('apps/%s/components' % APP, 'jcr:primaryType="nt:folder">')
names = ['page', 'container'] + ['c%d' % i for i in range(10)]
for name in names:
    write('apps/%s/components/%s' % (APP, name), 'jcr:primaryType="cq:Component" jcr:title="%s" componentGroup="Load"/>' % name)

write('content/%s' % APP, 'jcr:primaryType="sling:Folder">')
per_section = 100
for section in range((pages + per_section - 1) // per_section):
    out = []
    for i in range(min(per_section, pages - section * per_section)):
        kids = ''.join('<c%d jcr:primaryType="nt:unstructured" sling:resourceType="%s/components/c%d"/>' % (k, APP, (k + i) % 10)
                       for k in range(14))
        out.append('<p%d jcr:primaryType="cq:Page"><jcr:content jcr:primaryType="cq:PageContent" jcr:title="Page %d.%d" '
                   'sling:resourceType="%s/components/page" cq:lastModified="{Date}2026-11-01T10:00:00.000Z">'
                   '<root jcr:primaryType="nt:unstructured" sling:resourceType="%s/components/container">%s</root>'
                   '</jcr:content></p%d>' % (i, section, i, APP, APP, kids, i))
    write('content/%s/s%d' % (APP, section), 'jcr:primaryType="cq:Page"><jcr:content jcr:primaryType="cq:PageContent" jcr:title="Section %d" '
          'sling:resourceType="%s/components/page"/>%s' % (section, APP, ''.join(out)))

meta = os.path.join(pkg, 'META-INF', 'vault')
os.makedirs(meta, exist_ok=True)
with open(meta + '/filter.xml', 'w') as f:
    f.write('<?xml version="1.0" encoding="UTF-8"?>\n<workspaceFilter version="1.0"><filter root="/apps/%s"/><filter root="/content/%s"/>'
            '</workspaceFilter>\n' % (APP, APP))
with open(meta + '/properties.xml', 'w') as f:
    f.write('<?xml version="1.0" encoding="UTF-8" standalone="no"?>\n<!DOCTYPE properties SYSTEM "http://java.sun.com/dtd/properties.dtd">\n'
            '<properties><entry key="group">dept-audit-tmp</entry><entry key="name">load-site</entry><entry key="version">1</entry>'
            '<entry key="allowIndexDefinitions">false</entry></properties>\n')
target = os.path.join(root, 'load-site-1.zip')
with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as z:
    for d, _, files in os.walk(pkg):
        for f in files:
            z.write(os.path.join(d, f), os.path.relpath(os.path.join(d, f), pkg))
print('Wrote', target, '(%d pages, about %d nodes)' % (pages, pages * 17))
