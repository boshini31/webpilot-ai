const http = require('http');
const https = require('https');

function viaProxy(target) {
  return new Promise((resolve) => {
    const u = new URL(target);
    const req = http.request(
      { host: 'egress-proxy', port: 3128, path: target, headers: { Host: u.host } },
      (res) => { res.resume(); resolve(`VIA PROXY ${target} -> HTTP ${res.statusCode}`); }
    );
    req.on('error', (e) => resolve(`VIA PROXY ${target} -> ERROR ${e.code}`));
    req.setTimeout(8000, () => req.destroy());
    req.end();
  });
}

function direct(target) {
  return new Promise((resolve) => {
    const req = https.get(target, { timeout: 5000 }, (res) => {
      res.resume();
      resolve(`DIRECT ${target} -> HTTP ${res.statusCode}  (BAD: should be blocked)`);
    });
    req.on('error', (e) => resolve(`DIRECT ${target} -> blocked (${e.code})`));
    req.on('timeout', () => req.destroy());
  });
}

(async () => {
  console.log(await direct('https://example.com'));
  console.log(await viaProxy('http://example.com/'));
  console.log(await viaProxy('http://192.168.1.1/'));
  console.log(await viaProxy('http://127.0.0.1/'));
  console.log(await viaProxy('http://169.254.169.254/'));
  console.log(await viaProxy('http://host.docker.internal/'));
})();