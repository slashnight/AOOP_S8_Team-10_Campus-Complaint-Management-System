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

function parseArgs(argv) {
  const out = {};
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--help' || arg === '-h') {
      out.help = true;
    } else if (arg.startsWith('--') && i + 1 < argv.length) {
      out[arg.slice(2)] = argv[++i];
    }
  }
  return out;
}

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

function ask(rl, question, defaultVal = '') {
  const suffix = defaultVal ? ` (${defaultVal})` : '';
  return new Promise((resolve) => {
    rl.question(`${question}${suffix}: `, (ans) => {
      const trimmed = ans.trim();
      resolve(trimmed || defaultVal);
    });
  });
}

function askHidden(promptText) {
  if (!process.stdin.isTTY) {
    const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
    return new Promise((resolve) => {
      rl.question(`${promptText}: `, (ans) => {
        rl.close();
        resolve(ans.trim());
      });
    });
  }

  return new Promise((resolve) => {
    process.stdout.write(`${promptText}: `);
    const stdin = process.stdin;
    stdin.setRawMode(true);
    stdin.resume();
    stdin.setEncoding('utf8');

    let value = '';
    const onData = (ch) => {
      if (ch === '\r' || ch === '\n' || ch === '\u0004') {
        stdin.setRawMode(false);
        stdin.pause();
        stdin.removeListener('data', onData);
        process.stdout.write('\n');
        resolve(value);
      } else if (ch === '\u0003') {
        stdin.setRawMode(false);
        process.stdout.write('\nCancelled.\n');
        process.exit(1);
      } else if (ch === '\u007f' || ch === '\b') {
        if (value.length > 0) {
          value = value.slice(0, -1);
          process.stdout.write('\b \b');
        }
      } else {
        value += ch;
        process.stdout.write('*');
      }
    };
    stdin.on('data', onData);
  });
}

function spkiBase64ToPem(spkiB64) {
  const lines = spkiB64.match(/.{1,64}/g) || [spkiB64];
  return `-----BEGIN PUBLIC KEY-----\n${lines.join('\n')}\n-----END PUBLIC KEY-----\n`;
}

function encryptRsaOaep(spkiB64, payloadObj) {
  const pem = spkiBase64ToPem(spkiB64);
  const plaintext = Buffer.from(JSON.stringify({ ...payloadObj, ts: Date.now() }), 'utf8');

  if (plaintext.length <= 180) {
    return crypto
      .publicEncrypt(
        {
          key: pem,
          padding: crypto.constants.RSA_PKCS1_OAEP_PADDING,
          oaepHash: 'sha256',
        },
        plaintext
      )
      .toString('base64');
  }

  // Hybrid RSA-2048 OAEP + AES-256-GCM envelope for arbitrary-length provisioning payloads
  const aesKey = crypto.randomBytes(32);
  const iv = crypto.randomBytes(12);
  const wrappedKey = crypto.publicEncrypt(
    {
      key: pem,
      padding: crypto.constants.RSA_PKCS1_OAEP_PADDING,
      oaepHash: 'sha256',
    },
    aesKey
  );
  const cipher = crypto.createCipheriv('aes-256-gcm', aesKey, iv);
  const ct = Buffer.concat([cipher.update(plaintext), cipher.final(), cipher.getAuthTag()]);
  return `HYB1:${wrappedKey.toString('base64')}.${iv.toString('base64')}.${ct.toString('base64')}`;
}

async function provisionViaLiveServer(payload) {
  const keyRes = await fetch(`${backendBaseUrl}/api/auth/public-key`);
  if (!keyRes.ok) {
    throw new Error(`Failed to fetch server RSA-2048 public key (${keyRes.status}).`);
  }
  const { publicKey } = await keyRes.json();

  let tokenSerial = '';
  let tokenPasskey = '';
  const defaultTokenPath = path.join(rootDir, 'admin-physical-pass.token');
  if (fs.existsSync(defaultTokenPath)) {
    const parsed = JSON.parse(fs.readFileSync(defaultTokenPath, 'utf8'));
    tokenSerial = parsed.tokenSerial || '';
    tokenPasskey = parsed.tokenPasskey || '';
  }

  if (!tokenSerial || !tokenPasskey) {
    console.log('\n[Admin Clearance Required — Live Backend Detected]');
    const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
    tokenSerial = await ask(rl, 'Enter Existing Admin Physical Token Serial');
    rl.close();
    tokenPasskey = await askHidden('Enter Existing Admin Hardware Token Passkey');
  }

  const adminEnc = encryptRsaOaep(publicKey, { tokenSerial, tokenPasskey });
  const loginRes = await fetch(`${backendBaseUrl}/api/auth/admin/token-login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ encryptedPayload: adminEnc }),
  });
  const loginData = await loginRes.json();
  if (!loginRes.ok) {
    throw new Error(loginData.error || loginData.message || 'Admin physical token authentication failed.');
  }

  const provisionEnc = encryptRsaOaep(publicKey, payload);
  const saveRes = await fetch(`${backendBaseUrl}/api/admin/users`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${loginData.accessToken}`,
    },
    body: JSON.stringify({ encryptedPayload: provisionEnc }),
  });
  const saveData = await saveRes.json();
  if (!saveRes.ok) {
    throw new Error(saveData.error || saveData.message || `Provisioning failed (${saveRes.status}).`);
  }
  return saveData;
}

function getLatestMtimeMs(dirPath) {
  let latest = 0;
  if (!fs.existsSync(dirPath)) return 0;
  for (const entry of fs.readdirSync(dirPath, { withFileTypes: true })) {
    const full = path.join(dirPath, entry.name);
    if (entry.isDirectory()) {
      const sub = getLatestMtimeMs(full);
      if (sub > latest) latest = sub;
    } else {
      const m = fs.statSync(full).mtimeMs;
      if (m > latest) latest = m;
    }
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

    const mvnCmd = isWin ? 'mvnw.cmd' : './mvnw';
    const child = spawn(mvnCmd, ['-q', ...goals], {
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

async function provisionViaOfflineJavaCli(payload) {
  const runtimeCp = await ensureCompiledAndClasspath();
  const classesDir = path.join(backendDir, 'target', 'classes');
  const fullClasspath = `${classesDir}${path.delimiter}${runtimeCp}`;
  const encoded = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64');

  return new Promise((resolve, reject) => {
    // Invoke java directly (shell: false) to avoid cmd.exe '=' splitting and Maven Jansi/Guava warnings
    const child = spawn(
      'java',
      [
        '--enable-native-access=ALL-UNNAMED',
        '-cp',
        fullClasspath,
        'com.campusresolve.cli.VaultUserCli',
      ],
      {
        cwd: backendDir,
        shell: false,
        env: { ...process.env, CAMPUSRESOLVE_CLI_PAYLOAD_B64: encoded },
      }
    );

    let stdout = '';
    let stderr = '';
    child.stdout.on('data', (chunk) => { stdout += chunk.toString(); });
    child.stderr.on('data', (chunk) => { stderr += chunk.toString(); });

    child.on('close', (code) => {
      const combinedLines = `${stdout}\n${stderr}`.split(/\r?\n/);
      const match = combinedLines.find((l) => l.startsWith('VAULT_CLI_RESULT:'));
      if (match) {
        try {
          resolve(JSON.parse(match.slice('VAULT_CLI_RESULT:'.length)));
          return;
        } catch (err) {
          reject(err);
          return;
        }
      }
      const errLine = combinedLines.find((l) => l.startsWith('VAULT_CLI_ERROR:'));
      if (errLine) {
        reject(new Error(errLine.slice('VAULT_CLI_ERROR:'.length)));
        return;
      }
      reject(new Error(`Offline Vault CLI exited with code ${code}.\n${(stderr || stdout).trim()}`));
    });
  });
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  if (args.help) {
    console.log(`
CampusResolve — Encrypted Vault User Provisioner (Non-Admin Roles Only)
Supported Roles: COMPLAINT_STAFF, TEACHER, STUDENT (Admin credentials are hardware-locked and cannot be created here)
Usage:
  Interactive:  npm run vault:add-user
  Flags:        npm run vault:add-user -- --type COMPLAINT_STAFF --id 0005 --email staff2@gmail.com --branch Chennai --password "secret"
`);
    return;
  }

  const liveOnline = await isPortListening(backendPort);
  console.log('\n============================================================');
  console.log(' CampusResolve — Encrypted Vault User & Credential Manager');
  console.log(` Mode: ${liveOnline ? `LIVE SERVER (${backendBaseUrl} via RSA-2048 OAEP)` : 'OFFLINE DIRECT VAULT (AES-256-GCM + H2 CIPHER=AES)'}`);
  console.log(' Note: Admin credentials are hardware-locked (non-creatable)');
  console.log('============================================================\n');

  let targetType = (args.type || '').toUpperCase();
  let name = args.name || '';
  let idOrSerial = args.id || '';
  let email = args.email || '';
  let branch = args.branch || '';
  let department = args.department || '';
  let phoneNumber = args.phone || '';
  let secretOrPassword = args.password || '';

  if (targetType.includes('ADMIN') || targetType.includes('TOKEN')) {
    throw new Error('Security Policy: Admin credentials and hardware tokens are locked and cannot be created via vault:add-user.');
  }

  if (!targetType) {
    const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
    const choice = await ask(rl, 'Select Role [1=COMPLAINT_STAFF, 2=TEACHER, 3=STUDENT]', '1');
    const upperChoice = choice.toUpperCase();
    if (upperChoice.includes('ADMIN') || upperChoice.includes('TOKEN')) {
      rl.close();
      throw new Error('Security Policy: Admin credentials and hardware tokens are locked and cannot be created via vault:add-user.');
    }
    const map = {
      '1': 'COMPLAINT_STAFF',
      '2': 'TEACHER',
      '3': 'STUDENT',
      COMPLAINT_STAFF: 'COMPLAINT_STAFF',
      TEACHER: 'TEACHER',
      STUDENT: 'STUDENT',
    };
    targetType = map[upperChoice];
    if (!targetType) {
      rl.close();
      throw new Error(`Unsupported role selection '${choice}'. Only COMPLAINT_STAFF (1), TEACHER (2), or STUDENT (3) are allowed.`);
    }

    if (targetType === 'COMPLAINT_STAFF') {
      branch = await ask(rl, 'Assigned Branch (e.g. Hyderabad, Vijayawada, Chennai)');
      idOrSerial = await ask(rl, 'Staff ID No (e.g. 0005)');
      email = await ask(rl, 'Staff Email');
      name = await ask(rl, 'Display Name', branch ? `Complaint Management Staff - ${branch}` : 'Complaint Management Staff');
      department = await ask(rl, 'Department', 'Complaint Management Cell');
    } else {
      name = await ask(rl, 'Full Name');
      idOrSerial = await ask(rl, targetType === 'TEACHER' ? 'Faculty ID' : 'Roll Number');
      branch = await ask(rl, 'Branch (e.g. Hyderabad, Vijayawada)');
      department = await ask(rl, 'Department (e.g. CSE, ECE)');
      email = await ask(rl, 'College Email');
      phoneNumber = await ask(rl, 'Phone Number');
    }
    rl.close();

    secretOrPassword = await askHidden('Enter Account Password (min 6 chars)');
  }

  const payload = {
    targetType,
    name,
    idOrSerial,
    email,
    branch,
    department,
    phoneNumber,
    secretOrPassword,
  };

  console.log('\nEncrypting credentials (AES-256-GCM + Salted BCrypt-12) and syncing vault...');
  const result = liveOnline
    ? await provisionViaLiveServer(payload)
    : await provisionViaOfflineJavaCli(payload);

  console.log(`\n✔ [${result.status}] ${result.targetType} saved to encrypted database & campusresolve-vault.enc!`);
  if (result.name) console.log(`  • Name:   ${result.name}`);
  if (result.branch) console.log(`  • Branch: ${result.branch}`);
  if (result.manualMfaSecret) {
    console.log(`  • TOTP Authenticator Key: ${result.manualMfaSecret} (QR code will also show on first login)`);
  }
}

main().catch((err) => {
  console.error(`\n✖ Error: ${err.message}`);
  process.exit(1);
});
