// Opens the Component Audit console of a local Author, takes screenshots of its tabs and reports script errors and sideways overflow.
// Usage: PUPPETEER_DIR=<folder with node_modules/puppeteer-core> node tour.js [port]
const L = require('./lib.js');

(async () => {
  const c = await L.open({ width: 1280, height: 900 });
  await c.shot('run-audit', true);
  for (const name of ['Reports', 'Settings']) {
    await L.tab(c.page, name);
    await c.wait(1500);
    await c.shot(name.toLowerCase(), true);
  }
  console.log('overflow', JSON.stringify(await c.overflow()));
  await c.done();
})();
