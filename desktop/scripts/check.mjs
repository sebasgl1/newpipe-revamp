// Revisión rápida antes de empaquetar: que todos los archivos JavaScript se puedan leer.
import { execFileSync } from 'node:child_process';
import { readdirSync, statSync } from 'node:fs';
import path from 'node:path';

const files = [];
const walk = (dir) => {
  for (const name of readdirSync(dir)) {
    const p = path.join(dir, name);
    if (statSync(p).isDirectory()) {
      walk(p);
    } else if (/\.(c|m)?js$/.test(name)) {
      files.push(p);
    }
  }
};
walk('src');
for (const f of files) {
  execFileSync(process.execPath, ['--check', f], { stdio: 'inherit' });
}
console.log(`OK: ${files.length} archivos revisados`);
