import { readFile } from 'node:fs/promises';
import { relative, sep } from 'node:path';
import { ESLint } from 'eslint';

const baseline = JSON.parse(await readFile(new URL('./lint-baseline.json', import.meta.url), 'utf8'));
const eslint = new ESLint();
const results = await eslint.lintFiles(['.']);
const regressions = [];
let existingErrors = 0;

for (const result of results) {
  const file = relative(process.cwd(), result.filePath).split(sep).join('/');
  const counts = new Map();

  for (const message of result.messages.filter(item => item.severity === 2)) {
    const rule = message.ruleId;
    const count = (counts.get(rule) ?? 0) + 1;
    counts.set(rule, count);
    if (message.fatal || !rule || count > (baseline[file]?.[rule] ?? 0)) {
      regressions.push(`${file}:${message.line}:${message.column} ${message.message} (${rule ?? 'fatal'})`);
    } else {
      existingErrors++;
    }
  }
}

console.log(`ESLint: ${existingErrors} existing errors, ${regressions.length} new errors.`);
if (regressions.length > 0) {
  console.error(regressions.join('\n'));
  process.exitCode = 1;
}
