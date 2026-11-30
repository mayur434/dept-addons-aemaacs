// @ts-check
/** @type {import('@docusaurus/plugin-content-docs').SidebarsConfig} */
const sidebars = {
  docs: [
    'index',
    {type: 'category', label: 'Get started', collapsed: false, items: ['install', 'quick-start']},
    {
      type: 'category',
      label: 'Use the library',
      collapsed: false,
      items: ['console', 'document-components', 'library-page', 'refresh-and-publish'],
    },
    {type: 'category', label: 'Run it', collapsed: false, items: ['administration', 'troubleshooting']},
    {type: 'category', label: 'Develop it', collapsed: false, items: ['architecture', 'contributing', 'validation']},
  ],
};

module.exports = sidebars;
