// Triggers each Node-RED scenario and checks its summary. Exit code 0 only if every scenario passes.
// Env: NODE_RED_URL (default http://node-red:1880)
const nodeRed = process.env.NODE_RED_URL ?? 'http://node-red:1880';

const scenarios = {
  orders: (r) => [
    ['status', r.status === 'completed'],
    ['tool get_order_status', r.tool === 'get_order_status'],
    ['arguments.order_id A-1001', r.arguments?.order_id === 'A-1001'],
    ['answer quotes the tool output', typeof r.answer === 'string' && r.answer.includes('shipped')],
  ],
  weather: (r) => [
    ['status', r.status === 'completed'],
    ['tool get_weather', r.tool === 'get_weather'],
    ['arguments.city Lisbon', r.arguments?.city === 'Lisbon'],
    ['arguments.unit is an allowed enum value', ['celsius', 'fahrenheit'].includes(r.arguments?.unit)],
    ['answer quotes the tool output', typeof r.answer === 'string' && r.answer.includes('22 C, sunny')],
  ],
  retry: (r) => [
    ['message during the active run is refused with 400', r.firstMessage === 400],
    ['refusal names the active run', typeof r.firstError === 'string' && r.firstError.includes('while a run run_')],
    ['run cancelled', r.cancel === 'cancelled'],
    ['message after cancel accepted with 200', r.retryMessage === 200],
  ],
};

let failed = 0;
for (const [name, checks] of Object.entries(scenarios)) {
  let result;
  try {
    const response = await fetch(`${nodeRed}/e2e/${name}`, { method: 'POST', signal: AbortSignal.timeout(60_000) });
    result = await response.json();
  } catch (error) {
    result = { error: String(error) };
  }
  const failures = checks(result).filter(([, ok]) => !ok).map(([label]) => label);
  if (failures.length === 0) {
    console.log(`PASS ${name}`);
  } else {
    failed++;
    console.log(`FAIL ${name}: ${failures.join('; ')}\n     got ${JSON.stringify(result)}`);
  }
}
console.log(failed === 0 ? 'E2E: all scenarios passed' : `E2E: ${failed} scenario(s) failed`);
process.exit(failed === 0 ? 0 : 1);
