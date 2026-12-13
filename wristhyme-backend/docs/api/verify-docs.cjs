const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const root = path.resolve(__dirname, '../..');
const files = fs.readdirSync(__dirname).filter(name => name.endsWith('.md'));
const texts = files.map(name => ({ name, text: fs.readFileSync(path.join(__dirname, name), 'utf8') }));
const all = texts.map(item => item.text).join('\n');
let links = 0;
let jsonExamples = 0;
let javascriptExamples = 0;

for (const { name, text } of texts) {
  assert.equal((text.match(/^```/gm) || []).length % 2, 0, `${name}: unclosed fence`);
  for (const match of text.matchAll(/\[[^\]]*\]\(([^)]+)\)/g)) {
    const target = match[1];
    if (/^[a-z]+:\/\//i.test(target) || target.startsWith('#')) continue;
    const file = path.resolve(__dirname, target.split('#')[0]);
    assert.ok(fs.existsSync(file), `${name}: missing link ${target}`);
    links++;
  }
  for (const match of text.matchAll(/^```json\r?\n([\s\S]*?)^```/gm)) {
    JSON.parse(match[1]);
    jsonExamples++;
  }
  for (const match of text.matchAll(/^```javascript\r?\n([\s\S]*?)^```/gm)) {
    new vm.Script(match[1], { filename: name });
    javascriptExamples++;
  }
}

const sources = [
  'gateway/server.py',
  'gateway/watch_browse.py',
  'gateway/hot_charts.py',
  'gateway/plugin_routes.py',
  'gateway/admin_gateway.py',
  'admin/admin_server.py',
];
const routes = new Set();
for (const file of sources) {
  const source = fs.readFileSync(path.join(root, file), 'utf8');
  for (const match of source.matchAll(/['"]((?:\/admin\/api|\/api|\/internal)\/[a-z_-]+(?:\/[a-z_-]+)*)['"]/g)) {
    routes.add(match[1]);
  }
}
const index = texts.find(item => item.name === 'README.md').text;
for (const route of routes) {
  assert.ok(all.includes(route), `Undocumented source route: ${route}`);
  if (!route.startsWith('/internal/')) {
    assert.ok(index.includes(`\`${route}\``), `Missing index route: ${route}`);
  }
}

const indexed = new Set([...index.matchAll(/\| (?:GET|POST) \| `([^`]+)`/g)].map(match => match[1]));
assert.deepEqual([...indexed].sort(), [...routes].filter(route => !route.startsWith('/internal/')).sort(), 'Index and source routes differ');
const detailed = new Set([...all.matchAll(/^###.*`(GET|POST) ([^`]+)`/gm)].map(match => `${match[1]} ${match[2]}`));
for (const match of index.matchAll(/\| (GET|POST) \| `([^`]+)`/g)) {
  assert.ok(detailed.has(`${match[1]} ${match[2]}`), `Missing detailed method/route: ${match[1]} ${match[2]}`);
}
assert.ok(detailed.has('GET /plugins') && detailed.has('POST /run'), 'Missing runtime endpoints');
assert.ok(jsonExamples > 0 && javascriptExamples > 0, 'Expected executable-format examples');
console.log(JSON.stringify({
  status: 'passed', markdownFiles: files.length, localLinks: links,
  jsonExamples, javascriptExamples, sourceRoutes: routes.size,
  publicAndAdminRoutes: indexed.size, detailedEndpoints: detailed.size,
  networkRequests: 0,
}, null, 2));
