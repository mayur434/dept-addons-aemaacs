# Oracle sample

A deliberately small AEM project (`project/`) and content package (`pkg/`) with the result the retired extension's audit
engine produced for them (`expected-audit.json`). It is the first acceptance fixture for the Java port: load the same
structure into a repository and the numbers must match. The larger fixture (real content) is not in any repository.

What is in it:

| Item | Content |
| --- | --- |
| Components | `demo/components/hero`, `teaser`, `orphan` (group "Demo", HTL, no dialog, no Sling Model) |
| Pages | `/content/demo/en/home` (template `page-content`; uses hero once and teaser twice) and `/content/demo/en/about` (template `missing-template`; uses hero once) |
| Template | `/conf/demo/settings/wcm/templates/page-content`, whose structure contains a hero |
| Deliberate gaps | `about` points at a template that is not in the package; `demo/components/page` and `demo/components/container` are used but defined nowhere |

Expected headline numbers (`expected-audit.json`, `summary`): 3 components, 2 used and 1 unused (`orphan`), 2 pages,
1 template, 2 unresolved resource types, 1 unresolved template (`/conf/demo/settings/wcm/templates/missing-template`,
used by `/content/demo/en/about`), 0 duplicate pairs.

`expected-audit.json` has three placeholders that a comparison must ignore: `generatedAt` is `<ignored>`, and
`<PROJECT_ROOT>`, `<PACKAGE_DIR>` and `<SAMPLE_DIR>` stand for the machine-specific paths of the original run.

How it was produced: the reference engine built from the extension archive (see [../../context.md](../../context.md),
last part), run as `aem-catalog audit -p project --packages pkg --format json`.
