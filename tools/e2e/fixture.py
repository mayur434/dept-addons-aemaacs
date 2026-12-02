"""Builds a small invented project (two apps, templates, pages, fragments) as a content package, fixture-1.zip, in the folder given.

Usage: python3 fixture.py <folder>. Nothing in it comes from a client."""
import os, shutil, zipfile, sys
from xml.sax.saxutils import quoteattr
root = sys.argv[1]
os.makedirs(root, exist_ok=True)
jcr = os.path.join(root, 'pkg', 'jcr_root')
shutil.rmtree(os.path.join(root, 'pkg'), ignore_errors=True)
NS = ('xmlns:jcr="http://www.jcp.org/jcr/1.0" xmlns:nt="http://www.jcp.org/jcr/nt/1.0" xmlns:cq="http://www.day.com/jcr/cq/1.0" '
      'xmlns:sling="http://sling.apache.org/jcr/sling/1.0" xmlns:granite="http://www.adobe.com/jcr/granite/1.0"')
def attrs(p):
    return ''.join(' %s=%s' % (k, quoteattr(v)) for k, v in p.items())
def node(name, props, kids=()):
    return '<%s%s>%s</%s>' % (name, attrs(props), ''.join(kids), name)
def n(_n, rt=None, kids=(), **p):
    props = {'jcr:primaryType': 'nt:unstructured'}
    if rt: props['sling:resourceType'] = rt
    props.update(p)
    return node(_n, props, kids)
def write(path, props, kids=()):
    d = os.path.join(jcr, path); os.makedirs(d, exist_ok=True)
    open(os.path.join(d, '.content.xml'), 'w').write('<?xml version="1.0" encoding="UTF-8"?>\n<jcr:root %s%s>%s</jcr:root>\n' % (NS, attrs(props), ''.join(kids)))
def text(path, body):
    f = os.path.join(jcr, path); os.makedirs(os.path.dirname(f), exist_ok=True); open(f, 'w').write(body)
A, B = 'dept-audit-fixture', 'dept-audit-fixture-two'
def comp(app, name, title, super_type=None, htl=True, jsp=False, dialog=False, group=None, edit=False):
    p = {'jcr:primaryType': 'cq:Component', 'jcr:title': title}
    if super_type: p['sling:resourceSuperType'] = super_type
    p['componentGroup'] = group if group is not None else 'Fixture'
    if group == '': del p['componentGroup']
    base = 'apps/%s/components/%s' % (app, name)
    write(base, p)
    leaf = name.split('/')[-1]
    if htl: text('%s/%s.html' % (base, leaf), '<div class="%s">${properties.text}</div>\n' % leaf)
    if jsp: text('%s/%s.jsp' % (base, leaf), '<%@page session="false"%><div>old</div>\n')
    if dialog:
        write(base + '/_cq_dialog', {'jcr:primaryType': 'nt:unstructured', 'jcr:title': title, 'sling:resourceType': 'cq/gui/components/authoring/dialog'},
              [n('content', 'granite/ui/components/coral/foundation/container', [n('items', None, [
                  n('text', 'granite/ui/components/coral/foundation/form/textfield', name='./text', fieldLabel='Text')])])])
for app in (A, B):
    write('apps/%s' % app, {'jcr:primaryType': 'nt:folder'})
    write('apps/%s/components' % app, {'jcr:primaryType': 'nt:folder'})
comp(A, 'page', 'Fixture page', 'core/wcm/components/page/v3/page', htl=False)
comp(A, 'text', 'Text', 'core/wcm/components/text/v2/text', htl=False)
comp(A, 'teaser', 'Teaser', 'core/wcm/components/teaser/v1/teaser', dialog=True)
comp(A, 'hero', 'Hero', dialog=True)
comp(A, 'promo', 'Promo (inherits hero)', '%s/components/hero' % A, htl=False)
comp(A, 'unused', 'Unused', dialog=False, group='')
comp(A, 'oldjsp', 'Old JSP', htl=False, jsp=True)
comp(A, 'oldtext', 'Old text', 'foundation/components/text', htl=False)
comp(B, 'hero', 'Hero', dialog=True)
comp(B, 'banner', 'Banner', dialog=True)
def policies(app):
    base = 'conf/%s/settings/wcm/policies' % app
    write('conf/%s' % app, {'jcr:primaryType': 'sling:Folder'})
    write('conf/%s/settings' % app, {'jcr:primaryType': 'sling:Folder'})
    write(base, {'jcr:primaryType': 'cq:Page'}, [node('jcr:content', {'jcr:primaryType': 'nt:unstructured', 'sling:resourceType': 'wcm/core/components/policies/mappings'})] if False else [])
policies(A)
text('conf/%s/settings/wcm/policies/.content.xml' % A, '<?xml version="1.0" encoding="UTF-8"?>\n<jcr:root %s jcr:primaryType="cq:Page">%s</jcr:root>\n' % (NS,
    n(A, None, [n('components', None, [n('container', None, [n('policy_main', 'wcm/core/components/policy/policy',
        components='[group:Fixture,%s/components/oldjsp]' % A, **{'jcr:title': 'Main'})])])])))
def template(name, title, status):
    base = 'conf/%s/settings/wcm/templates/%s' % (A, name)
    write(base, {'jcr:primaryType': 'cq:Template'}, [node('jcr:content', {'jcr:primaryType': 'cq:PageContent', 'jcr:title': title, 'status': status})])
    write(base + '/structure', {'jcr:primaryType': 'cq:Page'}, [node('jcr:content', {'jcr:primaryType': 'cq:PageContent', 'sling:resourceType': '%s/components/page' % A},
        [n('root', 'core/wcm/components/container/v1/container', [n('banner', '%s/components/teaser' % A)])])])
    write(base + '/initial', {'jcr:primaryType': 'cq:Page'}, [node('jcr:content', {'jcr:primaryType': 'cq:PageContent', 'sling:resourceType': '%s/components/page' % A})])
    write(base + '/policies', {'jcr:primaryType': 'cq:Page'}, [node('jcr:content', {'jcr:primaryType': 'nt:unstructured', 'sling:resourceType': 'wcm/core/components/policies/mappings'},
        [n('root', 'wcm/core/components/policies/mapping', **{'cq:policy': '%s/components/container/policy_main' % A})])])
write('conf/%s/settings/wcm/templates' % A, {'jcr:primaryType': 'cq:Page'})
template('content', 'Content', 'enabled'); template('draft', 'Draft', 'draft'); template('old', 'Old', 'disabled'); template('spare', 'Spare', 'enabled')
def page(path, title, tpl, rt, kids=(), live=None, extra=None):
    p = {'jcr:primaryType': 'cq:PageContent', 'jcr:title': title, 'sling:resourceType': rt, 'cq:lastModified': '{Date}2026-11-01T10:00:00.000Z'}
    if tpl: p['cq:template'] = tpl
    if live: p.update({'cq:lastReplicationAction': 'Activate', 'cq:lastReplicated': '{Date}2026-11-02T10:00:00.000Z' if live == 'live' else '{Date}2026-10-01T10:00:00.000Z'})
    if extra: p.update(extra)
    write(path, {'jcr:primaryType': 'cq:Page'}, [node('jcr:content', p, kids)])
T = '/conf/%s/settings/wcm/templates/' % A
P = '%s/components/page' % A
def box(*kids): return [n('root', 'core/wcm/components/container/v1/container', list(kids))]
x = '/content/experience-fragments/%s/' % A
page('content/%s' % A, 'Fixture home', T + 'content', P, box(n('hero', '%s/components/hero' % A), n('text', '%s/components/text' % A),
     n('xf', 'core/wcm/components/experiencefragment/v1/experiencefragment', fragmentVariationPath=x + 'header/master')), live='live')
page('content/%s/news' % A, 'News', T + 'content', P, box(n('hero', '%s/components/hero' % A), n('hero2', '/apps/%s/components/hero' % A), n('promo', '%s/components/promo' % A)), live='changed')
page('content/%s/hidden' % A, 'Hidden', T + 'draft', P, box(n('text', '%s/components/text' % A), n('gone', '%s/components/gone' % A), n('legacy', 'foundation/components/image')))
page('content/%s/archive' % A, 'Archive', T + 'old', P, box(n('old', '%s/components/oldtext' % A)), live='live')
page('content/%s/lost' % A, 'Lost template', T + 'removed', P, box(n('banner', '%s/components/banner' % B)))
page('content/%s/bare' % A, 'No template', None, P)
page('content/%s' % B, 'Second home', T + 'content', P, box(n('hero', '%s/components/hero' % B), n('shared', '%s/components/hero' % A)), live='live')
write('content/experience-fragments/%s' % A, {'jcr:primaryType': 'sling:Folder'})
for frag, live in (('header', 'live'), ('spare', None)):
    write(x[1:] + frag, {'jcr:primaryType': 'cq:Page'}, [node('jcr:content', {'jcr:primaryType': 'cq:PageContent', 'jcr:title': frag.title(), 'sling:resourceType': 'cq/experience-fragments/components/experiencefragment'})])
    page(x[1:] + frag + '/master', frag.title() + ' master', '/libs/cq/experience-fragments/templates/experience-fragment-web-variation', 'cq/experience-fragments/components/xfpage',
         box(n('text', '%s/components/text' % A)), live=live, extra={'cq:xfVariantType': 'web', 'cq:xfMasterVariation': '{Boolean}true'})
roots = ['/apps/' + A, '/apps/' + B, '/conf/' + A, '/content/' + A, '/content/' + B, '/content/experience-fragments/' + A]
meta = os.path.join(root, 'pkg', 'META-INF', 'vault'); os.makedirs(meta, exist_ok=True)
open(meta + '/filter.xml', 'w').write('<?xml version="1.0" encoding="UTF-8"?>\n<workspaceFilter version="1.0">%s</workspaceFilter>\n' % ''.join('<filter root="%s"/>' % r for r in roots))
open(meta + '/properties.xml', 'w').write('<?xml version="1.0" encoding="UTF-8" standalone="no"?>\n<!DOCTYPE properties SYSTEM "http://java.sun.com/dtd/properties.dtd">\n<properties><entry key="group">dept-audit-tmp</entry><entry key="name">fixture</entry><entry key="version">1</entry><entry key="allowIndexDefinitions">false</entry></properties>\n')
with zipfile.ZipFile(os.path.join(root, 'fixture-1.zip'), 'w', zipfile.ZIP_DEFLATED) as z:
    base = os.path.join(root, 'pkg')
    for d, _, files in os.walk(base):
        for f in files: z.write(os.path.join(d, f), os.path.relpath(os.path.join(d, f), base))
print('Wrote', os.path.join(root, 'fixture-1.zip'))
