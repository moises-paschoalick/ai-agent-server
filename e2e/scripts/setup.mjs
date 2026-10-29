// Registers the fictitious assistants in the backend and writes their ids (run by the Node-RED container before it starts):
//   $OUTPUT  ->  ORDERS_ASSISTANT_ID=asst_...  WEATHER_ASSISTANT_ID=asst_...
// Env: ASSISTANTS_BASE_URL (e.g. http://agent-server:8080/v1), ASSISTANTS_API_KEY, OUTPUT (default /tmp/assistants.env)
import { readFile, writeFile } from 'node:fs/promises';

const baseUrl = process.env.ASSISTANTS_BASE_URL;
const apiKey = process.env.ASSISTANTS_API_KEY;
const output = process.env.OUTPUT ?? '/tmp/assistants.env';
const assistants = { ORDERS_ASSISTANT_ID: 'orders-support.json', WEATHER_ASSISTANT_ID: 'weather.json' };

const lines = [];
for (const [variable, file] of Object.entries(assistants)) {
  const body = await readFile(new URL(`../assistants/${file}`, import.meta.url), 'utf8');
  const response = await fetch(`${baseUrl}/assistants`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${apiKey}`, 'Content-Type': 'application/json' },
    body,
  });
  const json = await response.json();
  if (!response.ok || !/^asst_[A-Za-z0-9]{24}$/.test(json.id ?? '')) {
    console.error(`setup: could not register ${file}: ${response.status} ${JSON.stringify(json)}`);
    process.exit(1);
  }
  console.log(`setup: ${file} -> ${json.id}`);
  lines.push(`${variable}=${json.id}`);
}
await writeFile(output, lines.join('\n') + '\n');
console.log(`setup: wrote ${output}`);
