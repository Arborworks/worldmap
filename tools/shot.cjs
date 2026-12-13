// Headless screenshot: node tools/shot.cjs URL OUT.png [waitMs]   (needs playwright; see README)
const { chromium } = require(process.env.PLAYWRIGHT_DIR || 'playwright');
(async () => {
  const [url, out, wait] = process.argv.slice(2);
  const b = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] });
  const p = await b.newPage({ viewport: { width: 1280, height: 720 } });
  p.on('console', m => { if (m.type() === 'error' || m.type() === 'warning') console.log('console:', m.text()); });
  p.on('pageerror', e => console.log('pageerror:', e.message));
  await p.goto(url);
  await p.waitForFunction(() => window.__wm && window.__wm.idle, null, { timeout: 120000 });
  await p.waitForTimeout(+wait || 1500);
  console.log(await p.evaluate(() => document.getElementById('stats').textContent + ' | first chunk ms ' + window.__wm.S.firstLoadMs + ' | ' + document.getElementById('sse').textContent));
  await p.screenshot({ path: out });
  await b.close();
})();
