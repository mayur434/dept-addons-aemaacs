# Component Library documentation

A [Docusaurus](https://docusaurus.io) site about one add-on, the Component Library. Needs Node.js 20 or newer.

```bash
cd website
npm ci
npm start          # preview at http://localhost:3000
npm run build      # static site in website/build; fails on a broken link
npm run serve      # serve the built site
```

Published address: <https://mayur434.github.io/dept-addons-aemaacs/>. A push to `main` publishes the site in the GitHub
repository that has the variable `DOCS_PUBLISH` set to `true`; see the top of
[.github/workflows/docs.yml](../.github/workflows/docs.yml).

The pages are in `docs/`. This folder is identical in the AEM as a Cloud Service and AEM 6.5 repositories: change it in
the Cloud Service repository and merge it into the other one. It is not part of the Maven build.
