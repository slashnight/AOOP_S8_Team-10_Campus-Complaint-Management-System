import { spawn } from 'node:child_process';
import fs from 'node:fs';
import net from 'node:net';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const envPath = path.join(rootDir, '.env');

if (fs.existsSync(envPath)) {
  const lines = fs.readFileSync(envPath, 'utf8').split(/\r?\n/);
  for (const raw of lines) {
    const line = raw.trim();
    if (!line || line.startsWith('#') || !line.includes('=')) continue;
    const idx = line.indexOf('=');
    const key = line.slice(0, idx).trim();
    const val = line.slice(idx + 1).trim();
    if (!(key in process.env)) {
      process.env[key] = val;
    }
  }
}

const backendPort = Number(process.env.SERVER_PORT) || 8080;
const isWin = process.platform === 'win32';

function isPortListening(port) {
  return new Promise((resolve) => {
    const socket = new net.Socket();
    socket.setTimeout(1000);
    socket.once('connect', () => { socket.destroy(); resolve(true); });
    socket.once('timeout', () => { socket.destroy(); resolve(false); });
    socket.once('error', () => { socket.destroy(); resolve(false); });
    socket.connect(port, '127.0.0.1');
  });
}

const children = [];
function shutdown() {
  for (const child of children) {
    try {
      if (isWin && child.pid) {
        spawn('taskkill', ['/F', '/T', '/PID', String(child.pid)], { stdio: 'ignore' });
      } else {
        child.kill();
      }
    } catch {}
  }
  process.exit(0);
}
process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);

const backendAlreadyUp = await isPortListening(backendPort);
if (backendAlreadyUp) {
  console.log(`[CampusResolve] Java Spring Boot backend already listening on port ${backendPort}.`);
} else {
  console.log(`[CampusResolve] Starting Java Spring Boot backend on http://localhost:${backendPort} ...`);
  const mvnCmd = isWin ? 'mvnw.cmd' : './mvnw';
  const backendProc = spawn(mvnCmd, ['spring-boot:run'], {
    cwd: path.join(rootDir, 'backend'),
    stdio: 'inherit',
    shell: isWin,
    env: process.env,
  });
  children.push(backendProc);
}

console.log('[CampusResolve] Starting React + Vite frontend ...');
const frontendProc = spawn(isWin ? 'npm.cmd' : 'npm', ['--prefix', 'frontend-react', 'run', 'dev'], {
  cwd: rootDir,
  stdio: 'inherit',
  shell: isWin,
  env: process.env,
});
children.push(frontendProc);
