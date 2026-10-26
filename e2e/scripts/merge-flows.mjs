// Joins the per-scenario flow files into the single flows.json Node-RED loads.
// Usage: node merge-flows.mjs <output> <flow.json>...
import { readFile, writeFile } from 'node:fs/promises';

const [output, ...inputs] = process.argv.slice(2);
const nodes = [];
for (const input of inputs) {
  nodes.push(...JSON.parse(await readFile(input, 'utf8')));
}
await writeFile(output, JSON.stringify(nodes, null, 2));
console.log(`merge-flows: ${inputs.length} flows, ${nodes.length} nodes -> ${output}`);
