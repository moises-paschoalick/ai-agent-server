#!/usr/bin/env bash
# Manual multi-provider smoke test (CA-12), with real keys, outside ./gradlew test.
# Registers the orders assistant once and runs the client tool cycle (T-01) once per model, changing only `model`:
#   thread -> run -> requires_action (get_order_status) -> submit "shipped" -> completed -> answer
#
# Usage: API_KEY=<AGENT_API_KEYS key> [BASE_URL=http://localhost:8080/v1] e2e/smoke-providers.sh <provider:model>...
#   e2e/smoke-providers.sh openai:gpt-5.4-mini anthropic:claude-sonnet-4-5 gemini:gemini-2.5-flash
# Needs curl and jq. Exits with 1 if any model does not complete the cycle.
set -uo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080/v1}"
: "${API_KEY:?set API_KEY to a key from AGENT_API_KEYS}"
[ "$#" -gt 0 ] || { echo "usage: API_KEY=... $0 <provider:model>..." >&2; exit 2; }
HERE="$(cd "$(dirname "$0")" && pwd)"

api() { # method path [json]
  curl -s -X "$1" "$BASE_URL$2" -H "Authorization: Bearer $API_KEY" -H "Content-Type: application/json" ${3:+-d "$3"}
}

poll() { # thread run -> prints the run once it leaves queued/in_progress (60 s max)
  local run
  for _ in $(seq 1 120); do
    run=$(api GET "/threads/$1/runs/$2")
    case "$(jq -r .status <<<"$run")" in queued|in_progress|cancelling) sleep 0.5 ;; *) echo "$run"; return ;; esac
  done
  echo "$run"
}

ASSISTANT=$(api POST /assistants "$(cat "$HERE/assistants/orders-support.json")" | jq -r '.id // empty')
[ -n "$ASSISTANT" ] || { echo "could not register the assistant at $BASE_URL" >&2; exit 1; }
echo "assistant $ASSISTANT"

failed=0
for model in "$@"; do
  thread=$(api POST /threads '{"messages":[{"role":"user","content":"What is the status of order A-1001?"}]}' | jq -r .id)
  created=$(api POST "/threads/$thread/runs" "$(jq -nc --arg a "$ASSISTANT" --arg m "$model" '{assistant_id:$a, model:$m}')")
  run=$(jq -r '.id // empty' <<<"$created")
  if [ -z "$run" ]; then
    echo "FAIL $model: run not created: $(jq -c '.error // .' <<<"$created")"; failed=1; continue
  fi
  state=$(poll "$thread" "$run")
  if [ "$(jq -r .status <<<"$state")" = requires_action ]; then
    outputs=$(jq -c '{tool_outputs: [.required_action.submit_tool_outputs.tool_calls[]
      | {tool_call_id: .id, output: (if .function.name == "get_order_status" then "shipped" else "unknown tool" end)}]}' <<<"$state")
    tool=$(jq -r '.required_action.submit_tool_outputs.tool_calls[0] | "\(.function.name) \(.function.arguments)"' <<<"$state")
    api POST "/threads/$thread/runs/$run/submit_tool_outputs" "$outputs" >/dev/null
    state=$(poll "$thread" "$run")
  else
    tool="(no tool call)"
  fi
  status=$(jq -r .status <<<"$state")
  if [ "$status" = completed ]; then
    answer=$(api GET "/threads/$thread/messages?limit=1" | jq -r '.data[0].content[0].text.value')
    echo "PASS $model: $tool -> $answer ($(jq -r .usage.total_tokens <<<"$state") tokens)"
  else
    echo "FAIL $model: status $status $(jq -c .last_error <<<"$state")"; failed=1
  fi
done
exit "$failed"
