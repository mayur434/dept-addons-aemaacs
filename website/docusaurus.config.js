// @ts-check
// Documentation of DEPT Addons: Component Library (Component Inventory) and Component Audit. The same files live in both
// repositories.
const {themes} = require('prism-react-renderer');

/** @type {import('@docusaurus/types').Config} */
const config = {
  title: 'DEPT Addons',
  tagline: 'Add-ons for Adobe Experience Manager',
  // The docs workflow passes the address of the hosting site. Locally the site is served from the root.
  url: process.env.DOCS_URL || 'http://localhost',
  baseUrl: `${process.env.DOCS_BASE_PATH || ''}/`,
  onBrokenLinks: 'throw',
  onBrokenAnchors: 'throw',
  // .md files are read as plain Markdown, so <project> and braces need no escaping.
  markdown: {format: 'detect', mermaid: true, hooks: {onBrokenMarkdownLinks: 'throw'}},
  themes: ['@docusaurus/theme-mermaid'],
  clientModules: [require.resolve('./src/zoom.js')],
  i18n: {defaultLocale: 'en', locales: ['en']},
  presets: [
    [
      'classic',
      /** @type {import('@docusaurus/preset-classic').Options} */
      ({
        docs: {routeBasePath: '/', sidebarPath: './sidebars.js'},
        blog: false,
        pages: false,
        theme: {customCss: './src/css/custom.css'},
      }),
    ],
  ],
  themeConfig:
    /** @type {import('@docusaurus/preset-classic').ThemeConfig} */
    ({
      colorMode: {defaultMode: 'light', respectPrefersColorScheme: true},
      docs: {sidebar: {hideable: true, autoCollapseCategories: false}},
      tableOfContents: {minHeadingLevel: 2, maxHeadingLevel: 3},
      // wide boxes, so a label stays on one line and a flow stays short
      mermaid: {theme: {light: 'neutral', dark: 'dark'}, options: {flowchart: {wrappingWidth: 460, nodeSpacing: 28, rankSpacing: 30, padding: 10}}},
      navbar: {
        title: 'DEPT Addons',
        items: [
          {to: '/component-library', label: 'Component Library', position: 'left'},
          {to: '/component-audit', label: 'Component Audit', position: 'left'},
          {to: '/install', label: 'Install', position: 'right'},
          {to: '/platforms', label: 'AEMaaCS and AEMams', position: 'right'},
        ],
      },
      footer: {
        style: 'dark',
        links: [
          {
            title: 'Component Library',
            items: [
              {label: 'Overview', to: '/component-library'},
              {label: 'Quick start', to: '/quick-start'},
              {label: 'Tech stack', to: '/tech-stack'},
            ],
          },
          {
            title: 'Component Audit',
            items: [
              {label: 'Overview', to: '/component-audit'},
              {label: 'Quick start', to: '/component-audit/quick-start'},
              {label: 'Tech stack', to: '/component-audit/tech-stack'},
            ],
          },
          {
            title: 'Run it',
            items: [
              {label: 'Install', to: '/install'},
              {label: 'AEMaaCS and AEMams', to: '/platforms'},
              {label: 'Contributing', to: '/contributing'},
            ],
          },
        ],
        copyright: 'DEPT Addons. Internal documentation.',
      },
      prism: {theme: themes.github, darkTheme: themes.dracula, additionalLanguages: ['bash', 'json']},
    }),
};

module.exports = config;
