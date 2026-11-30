// @ts-check
// Documentation of one add-on: the Component Library (Component Inventory). The same files live in both repositories.
const {themes} = require('prism-react-renderer');

/** @type {import('@docusaurus/types').Config} */
const config = {
  title: 'Component Library',
  tagline: 'DEPT Addons for Adobe Experience Manager',
  // The docs workflow passes the address of the hosting site. Locally the site is served from the root.
  url: process.env.DOCS_URL || 'http://localhost',
  baseUrl: `${process.env.DOCS_BASE_PATH || ''}/`,
  onBrokenLinks: 'throw',
  onBrokenAnchors: 'throw',
  // .md files are read as plain Markdown, so <project> and braces need no escaping.
  markdown: {format: 'detect', hooks: {onBrokenMarkdownLinks: 'throw'}},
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
      navbar: {title: 'Component Library', items: [{to: '/install', label: 'Install', position: 'left'}]},
      footer: {style: 'dark', copyright: 'DEPT Addons. Internal documentation.'},
      prism: {theme: themes.github, darkTheme: themes.dracula, additionalLanguages: ['bash', 'json']},
    }),
};

module.exports = config;
