import { spawn } from 'node:child_process';
import crypto from 'node:crypto';
import fs from 'node:fs';
import net from 'node:net';
import path from 'node:path';
import readline from 'node:readline';
import { fileURLToPath } from 'node:url';

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const backendDir = path.join(rootDir, 'backend');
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
const backendBaseUrl = `http://localhost:${backendPort}`;
const isWin = process.platform === 'win32';

function isPortListening(port) {
  return new Promise((resolve) => {
    const socket = new net.Socket();
    socket.setTimeout(800);
    socket.once('connect', () => { socket.destroy(); resolve(true); });
    socket.once('timeout', () => { socket.destroy(); resolve(false); });
    socket.once('error', () => { socket.destroy(); resolve(false); });
    socket.connect(port, '127.0.0.1');
  });
}

function spkiBase64ToPem(spkiB64) {
  const lines = spkiB64.match(/.{1,64}/g) || [spkiB64];
  return `-----BEGIN PUBLIC KEY-----\n${lines.join('\n')}\n-----END PUBLIC KEY-----\n`;
}

function encryptRsaOaep(spkiB64, payloadObj) {
  const pem = spkiBase64ToPem(spkiB64);
  const plaintext = Buffer.from(JSON.stringify({ ...payloadObj, ts: Date.now() }), 'utf8');
  return crypto
    .publicEncrypt(
      { key: pem, padding: crypto.constants.RSA_PKCS1_OAEP_PADDING, oaepHash: 'sha256' },
      plaintext
    )
    .toString('base64');
}

function getLatestMtimeMs(dirPath) {
  let latest = 0;
  if (!fs.existsSync(dirPath)) return 0;
  for (const entry of fs.readdirSync(dirPath, { withFileTypes: true })) {
    const full = path.join(dirPath, entry.name);
    const m = entry.isDirectory() ? getLatestMtimeMs(full) : fs.statSync(full).mtimeMs;
    if (m > latest) latest = m;
  }
  return latest;
}

function ensureCompiledAndClasspath() {
  const cliClassFile = path.join(backendDir, 'target', 'classes', 'com', 'campusresolve', 'cli', 'VaultUserCli.class');
  const cpFile = path.join(backendDir, 'target', 'runtime-classpath.txt');
  const pomFile = path.join(backendDir, 'pom.xml');
  const srcMainDir = path.join(backendDir, 'src', 'main');

  const latestSrcMtime = Math.max(
    fs.existsSync(pomFile) ? fs.statSync(pomFile).mtimeMs : 0,
    getLatestMtimeMs(srcMainDir)
  );
  const classReady = fs.existsSync(cliClassFile) && fs.statSync(cliClassFile).mtimeMs >= latestSrcMtime;
  const cpReady = fs.existsSync(cpFile) && fs.statSync(cpFile).mtimeMs >= (fs.existsSync(pomFile) ? fs.statSync(pomFile).mtimeMs : 0);

  if (classReady && cpReady) {
    return Promise.resolve(fs.readFileSync(cpFile, 'utf8').trim());
  }

  return new Promise((resolve, reject) => {
    const goals = [];
    if (!classReady) goals.push('compile');
    if (!cpReady) {
      goals.push('dependency:build-classpath');
      goals.push(isWin ? '"-Dmdep.outputFile=target/runtime-classpath.txt"' : '-Dmdep.outputFile=target/runtime-classpath.txt');
    }
    const child = spawn(isWin ? 'mvnw.cmd' : './mvnw', ['-q', ...goals], {
      cwd: backendDir,
      shell: isWin,
      env: process.env,
    });
    let stderr = '';
    child.stderr.on('data', (c) => { stderr += c.toString(); });
    child.on('close', (code) => {
      if (code !== 0 || !fs.existsSync(cpFile)) {
        reject(new Error(`Failed to prepare Java runtime classpath (exit ${code}).\n${stderr}`));
        return;
      }
      resolve(fs.readFileSync(cpFile, 'utf8').trim());
    });
  });
}

async function fetchViaLiveServer() {
  const keyRes = await fetch(`${backendBaseUrl}/api/auth/public-key`);
  if (!keyRes.ok) throw new Error(`Failed to fetch server RSA-2048 public key (${keyRes.status}).`);
  const { publicKey } = await keyRes.json();

  let tokenSerial = '';
  let tokenPasskey = '';
  const defaultTokenPath = path.join(rootDir, 'admin-physical-pass.token');
  if (fs.existsSync(defaultTokenPath)) {
    const parsed = JSON.parse(fs.readFileSync(defaultTokenPath, 'utf8'));
    tokenSerial = parsed.tokenSerial || '';
    tokenPasskey = parsed.tokenPasskey || '';
  } else {
    const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
    tokenSerial = await new Promise((r) => rl.question('Admin Physical Token Serial: ', (a) => r(a.trim())));
    tokenPasskey = await new Promise((r) => rl.question('Admin Hardware Passkey: ', (a) => r(a.trim())));
    rl.close();
  }

  const adminEnc = encryptRsaOaep(publicKey, { tokenSerial, tokenPasskey });
  const loginRes = await fetch(`${backendBaseUrl}/api/auth/admin/token-login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ encryptedPayload: adminEnc }),
  });
  const loginData = await loginRes.json();
  if (!loginRes.ok) throw new Error(loginData.error || 'Admin token verification failed.');

  const listRes = await fetch(`${backendBaseUrl}/api/admin/users`, {
    headers: { Authorization: `Bearer ${loginData.accessToken}` },
  });
  const listData = await listRes.json();
  if (!listRes.ok) throw new Error(listData.error || `Failed to inspect vault (${listRes.status}).`);
  return listData;
}

async function fetchViaOfflineJavaCli() {
  const runtimeCp = await ensureCompiledAndClasspath();
  const classesDir = path.join(backendDir, 'target', 'classes');
  const fullClasspath = `${classesDir}${path.delimiter}${runtimeCp}`;

  return new Promise((resolve, reject) => {
    const child = spawn(
      'java',
      ['--enable-native-access=ALL-UNNAMED', '-cp', fullClasspath, 'com.campusresolve.cli.VaultUserCli'],
      {
        cwd: backendDir,
        shell: false,
        env: { ...process.env, CAMPUSRESOLVE_CLI_ACTION: 'LIST' },
      }
    );

    let stdout = '';
    let stderr = '';
    child.stdout.on('data', (c) => { stdout += c.toString(); });
    child.stderr.on('data', (c) => { stderr += c.toString(); });

    child.on('close', (code) => {
      const combined = `${stdout}\n${stderr}`.split(/\r?\n/);
      const match = combined.find((l) => l.startsWith('VAULT_CLI_RESULT:'));
      if (match) {
        resolve(JSON.parse(match.slice('VAULT_CLI_RESULT:'.length)));
        return;
      }
      const errLine = combined.find((l) => l.startsWith('VAULT_CLI_ERROR:'));
      if (errLine) {
        reject(new Error(errLine.slice('VAULT_CLI_ERROR:'.length)));
        return;
      }
      reject(new Error(`Offline Vault Inspector exited with code ${code}.\n${(stderr || stdout).trim()}`));
    });
  });
}

function parseRoleArg(argv) {
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === '--role' && i + 1 < argv.length) {
      return argv[i + 1].trim().toUpperCase();
    }
  }
  return 'ALL';
}

async function main() {
  const roleFilter = parseRoleArg(process.argv.slice(2));
  const validRoles = ['ALL', 'STUDENT', 'TEACHER', 'COMPLAINT_STAFF'];
  if (!validRoles.includes(roleFilter)) {
    throw new Error(`Unsupported --role '${roleFilter}'. Use STUDENT, TEACHER, COMPLAINT_STAFF, or ALL.`);
  }

  const roleTitleMap = {
    ALL: 'Encrypted Database Credential Summary (All Non-Admin Roles)',
    STUDENT: 'Encrypted Database — STUDENT Credentials Only',
    TEACHER: 'Encrypted Database — TEACHER / FACULTY Credentials Only',
    COMPLAINT_STAFF: 'Encrypted Database — COMPLAINT MANAGEMENT STAFF Credentials Only',
  };

  const liveOnline = await isPortListening(backendPort);
  console.log('\n============================================================');
  console.log(` CampusResolve — ${roleTitleMap[roleFilter]}`);
  console.log(` Source: ${liveOnline ? `LIVE SERVER (${backendBaseUrl})` : 'ENCRYPTED VAULT (backend/data/campusresolve_vault.mv.db)'}`);
  console.log('============================================================\n');

  const summary = liveOnline ? await fetchViaLiveServer() : await fetchViaOfflineJavaCli();
  const allAccounts = Array.isArray(summary.accounts) ? summary.accounts : [];
  const filteredAccounts = roleFilter === 'ALL'
    ? allAccounts
    : allAccounts.filter((a) => String(a.role).toUpperCase() === roleFilter);

  if (roleFilter === 'ALL') {
    console.log(`Total Non-Admin Credentials : ${summary.totalNonAdminUsers}`);
    console.log(`  • Complaint Staff         : ${summary.complaintStaff}`);
    console.log(`  • Teachers / Faculty      : ${summary.teachers}`);
    console.log(`  • Students                : ${summary.students}`);
    console.log(`  • Admin Hardware Tokens   : ${summary.lockedAdminHardwareTokens} (locked — details hidden)\n`);
  } else if (roleFilter === 'STUDENT') {
    console.log(`Total Student Credentials   : ${filteredAccounts.length}\n`);
  } else if (roleFilter === 'TEACHER') {
    console.log(`Total Teacher Credentials   : ${filteredAccounts.length}\n`);
  } else if (roleFilter === 'COMPLAINT_STAFF') {
    console.log(`Total Complaint Staff       : ${filteredAccounts.length}\n`);
  }

  if (filteredAccounts.length > 0) {
    console.table(
      filteredAccounts.map((a) => ({
        Role: a.role,
        Branch: a.branch,
        Department: a.department,
        ID_or_Roll: a.rollOrId,
        Email: a.email,
        Phone: a.phone,
        Name: a.name,
        MFA: a.mfaEnabled ? 'Verified' : 'Pending QR',
      }))
    );
  } else {
    console.log(`No ${roleFilter === 'ALL' ? 'non-admin' : roleFilter} credentials found in the encrypted database.`);
  }
}

main().catch((err) => {
  console.error(`\n✖ Error: ${err.message}`);
  process.exit(1);
});
