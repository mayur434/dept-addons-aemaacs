// @ts-check
/** One section for each add-on, with the same categories. Pages both need are shared and linked with "ref". */
const group = (label, items) => ({type: 'category', label, collapsed: false, items});
const addon = (label, overview, items) => ({type: 'category', label, link: {type: 'doc', id: overview}, items});

/** @type {import('@docusaurus/plugin-content-docs').SidebarsConfig} */
const sidebars = {
  docs: [
    'index',
    addon('Component Library', 'component-library', [
      group('Get started', ['install', 'quick-start']),
      group('Use it', ['console', 'document-components', 'library-page', 'refresh-and-publish']),
      group('Run it', ['administration', 'troubleshooting']),
      group('Tech and development', ['tech-stack', 'architecture', 'platforms', 'contributing', 'validation']),
    ]),
    addon('Component Audit', 'component-audit/overview', [
      group('Get started', [
        {type: 'ref', id: 'install', label: 'Install the package'},
        'component-audit/install',
        'component-audit/quick-start',
      ]),
      group('Use it', [
        'component-audit/console',
        'component-audit/excel-report',
        'component-audit/scheduling',
        'component-audit/limits',
        'component-audit/email-and-notifications',
      ]),
      group('Run it', ['component-audit/administration', 'component-audit/troubleshooting']),
      group('Tech and development', [
        'component-audit/tech-stack',
        'component-audit/architecture',
        {type: 'ref', id: 'platforms'},
        {type: 'ref', id: 'contributing'},
        'component-audit/validation',
      ]),
    ]),
  ],
};

module.exports = sidebars;
