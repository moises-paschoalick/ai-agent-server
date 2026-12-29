
export enum MessageRole {
  USER = 'user',
  ASSISTANT = 'assistant',
  TOOL_CALL = 'tool_call',
  TOOL_RESULT = 'tool_result',
  SYSTEM = 'system'
}

export interface ToolDefinition {
  id: string;
  name: string;
  description: string;
  inputStructure: string; // JSON string representation
  is_system?: boolean;
}

/** An audio or PDF of a user message; `url` and `text` are null until the server has read it. */
export interface MessageFile {
  name: string;
  type: 'audio' | 'document';
  url: string | null;
  /** What the assistant got from the file. */
  text: string | null;
}

export interface Message {
  id: string;
  role: MessageRole;
  content: string;
  /** Images of a user message, as data URLs. */
  images?: string[];
  files?: MessageFile[];
  timestamp: number;
  toolDetails?: {
    toolName: string;
    toolCallId?: string;
    toolInput?: any;
    toolOutput?: string;
  };
  /** metadata of the backend answer (latency_ms, ttft_ms, total_tokens, model). */
  metadata?: Record<string, any>;
  /** Text still arriving (streamed answer). */
  streaming?: boolean;
  /** The answer failed after part of it was shown; the text so far is kept. */
  error?: string;
  /** Why the answer is not whole: stopped (run_cancelled) or cut by the token limit (max_completion_tokens). */
  incompleteReason?: string;
}

/** A sync thread as summarized by GET /threads/summaries; times in ms. */
export interface Thread {
  conversation_id: string;
  name: string; // title, or the short id when the thread has no user message yet
  title: string | null;
  assistantId: string | null;
  messageCount: number;
  createdAt: number;
  lastActivityAt: number;
  contact: ThreadContact | null; // the contact of a channel talking in it now
}

export interface ThreadContact {
  channel_id: string;
  id: string;
  name: string;
}

/** Threads of one assistant in the thread menu; assistantId null is "no assistant". */
export interface ThreadGroup {
  assistantId: string | null;
  label: string;
  threads: Thread[];
}

export interface AssistantConfig {
  name: string;
  systemInstructions: string;
  model: string;
  tools: ToolDefinition[];
}

export interface ChatResponse {
  type?: 'tool_call';
  tool?: string;
  tool_call_id?: string;
  tool_input?: any;
  content?: string; // Standard text response if not a tool call
}

/** A /v1 assistant as listed: GET /v1/assistants. */
export interface AssistantSummary {
  id: string;
  name: string | null;
  model: string;
  toolCount: number;
  createdAt: number; // ms
}

export interface AssistantToolView {
  name: string;
  description?: string;
  parameters?: unknown;
}

/** A /v1 assistant with every field, read-only in the UI: GET /v1/assistants/{id}. */
export interface AssistantDetail extends AssistantSummary {
  description: string | null;
  instructions: string | null;
  tools: AssistantToolView[];
  metadata: Record<string, string>;
  temperature: number | null;
  topP: number | null;
  /** The model may ask for several tools in one answer (on unless turned off). */
  parallelToolCalls: boolean;
  responseFormat: unknown;
  raw: unknown;
}

/** POST /assistants/generate: instructions and tools (OpenAI format) proposed for a new assistant. */
export interface AssistantProposal {
  instructions: string;
  tools: { type: 'function'; function: { name: string; description?: string; parameters?: unknown } }[];
}

/** Fields of the assistant editor; numbers and JSON stay as text while being edited. */
export interface AssistantForm {
  name: string;
  description: string;
  model: string;
  temperature: string;
  topP: string;
  parallelToolCalls: boolean;
  tools: string; // JSON: list in the OpenAI format
  metadata: string; // JSON object
  /** Ids of the linked knowledge bases. */
  knowledge: string[];
}

export type McpAuthType = 'none' | 'bearer' | 'header';

export interface McpTool {
  name: string;
  description?: string;
  parameters?: unknown;
  /** The service says it only reads; it is the service's word. */
  read_only: boolean;
  available: boolean;
  /** Why it is not available. */
  reason?: string;
}

/** A server of /mcp-servers. `tools`: the list someone accepted, the one the models get. */
export interface McpServer {
  id: string;
  name: string;
  url: string;
  auth: { type: McpAuthType; header_name?: string; secret_set: boolean };
  tools: McpTool[];
  tools_updated_at: number;
  assistants: { id: string; name: string | null }[];
  created_at: number;
  updated_at: number;
}

/** What the service offers now against the stored list; `digest` accepts it. */
export interface McpChanges {
  digest: string;
  added: McpTool[];
  changed: { name: string; before: McpTool; after: McpTool }[];
  removed: McpTool[];
}

/** GET /knowledge-bases/status: `reason` says what is missing when the bases are not available. */
export interface KnowledgeStatus {
  available: boolean;
  reason: string | null;
  default_embedding_model: string | null;
  /** The suggested ones, of the providers that have a key; `price`: US$ per 1M tokens. */
  embedding_models: { id: string; recommended: boolean; price: number | null; note: string | null }[];
  max_chunks_per_assistant: number;
  /** The server has APIFY_TOKEN. */
  youtube_available: boolean;
}

export interface KnowledgeBase {
  id: string;
  name: string;
  description: string | null;
  embedding_model: string;
  created_at: number;
  documents: { total: number; completed: number; in_progress: number; failed: number };
  chunks: number;
  /** `chunks`: of every base of the assistant. */
  assistants: { id: string; name: string | null; chunks: number; over_limit: boolean }[];
}

export interface KnowledgeDocument {
  id: string;
  name: string;
  mime_type: string;
  size: number;
  status: 'in_progress' | 'completed' | 'failed';
  error_code: string | null;
  error: string | null;
  /** The video it comes from; its size is 0 until the captions come. */
  source_url: string | null;
  /** Pages of a PDF that are images, left out. */
  skipped_pages: number;
  /** Which ones; empty in a document indexed before the server kept them. */
  skipped_page_numbers?: number[];
  chunks: number;
  tokens: number;
  created_at: number;
}

/** A result of POST /v1/vector_stores/{id}/search. */
export interface KnowledgeMatch {
  file_id: string;
  filename: string;
  score: number;
  attributes: { page?: number };
  content: { type: string; text: string }[];
}

/** Item of GET /v1/models: `id` is the value for `model`; favorites come first. */
export interface ModelInfo {
  id: string;
  owned_by: string;
  display_name: string | null;
  context_window: number | null;
  favorite: boolean;
  /** Release date in Unix seconds, 0 when unknown. */
  created?: number;
  /** What the model reads ("text", "image", "file"...); null when the provider does not say. */
  input_modalities?: string[] | null;
  /** What the model returns ("text", "image"...); null when the provider does not say. Only the text is used. */
  output_modalities?: string[] | null;
  /** Whether the model takes tools; null when the provider does not say. */
  supports_tools?: boolean | null;
  /** False when the model refuses temperature and top P: the server does not send them. */
  supports_sampling?: boolean;
  /** US$ per 1M tokens; null when the provider gives no fixed price. */
  pricing?: { input: number; output: number } | null;
  /** Artificial Analysis Intelligence Index (0-100) and position in OpenRouter's weekly top; null when unknown. */
  scores?: { intelligence: number | null; popularity: number | null } | null;
}

/** A step of a channel message, or the connection of a channel; `error` says why it failed. */
export interface StepState {
  status: string;
  error: string | null;
}

export type AudioReply = 'never' | 'on_audio' | 'always';

export type ChannelType = 'telegram' | 'whatsapp' | 'web';

/** The number of a WhatsApp channel. The access token and the app secret are write-only; the hints are null when unreadable. */
export interface WhatsAppChannel {
  phone_number_id: string;
  display_phone: string;
  verified_name: string;
  access_token_hint: string | null;
  app_secret_hint: string | null;
  /** Empty: anyone is answered. */
  allowed_numbers: string[];
  /** Goes after the public address of the server. */
  webhook_path: string;
  verify_token: string;
  /** Seconds; null until Meta calls. */
  verified_at: number | null;
  last_event_at: number | null;
}

/** A Telegram bot, a WhatsApp number or a web chat answered by an assistant: GET /channels. The token is write-only. */
export interface Channel {
  id: string;
  type: ChannelType;
  name: string;
  /** Only in Telegram channels. */
  bot: { id: number; username: string } | null;
  /** Only in WhatsApp channels. */
  whatsapp: WhatsAppChannel | null;
  /** Start and end of the token, such as 123456…WXYZ; null when the server cannot read it. */
  bot_token_hint: string | null;
  assistant_id: string;
  required_group_id: string | null;
  refusal_text: string;
  failure_text: string;
  /** Whether the contact gets failure_text when there is no answer. */
  send_failure_text: boolean;
  /** Shows the bot typing while the assistant answers. */
  typing: boolean;
  /** "provider:model" that reads each kind of message; null ignores it. */
  transcription_model: string | null;
  image_model: string | null;
  /** When the answer also goes as a voice message. */
  audio_reply: AudioReply;
  speech_model: string | null;
  speech_voice: string | null;
  /** PDFs are read; scanned pages need image_model. */
  read_pdf: boolean;
  /** The files received are stored until their message is deleted. */
  keep_files: boolean;
  /** Web chat: first message shown to the visitor. */
  welcome_text: string | null;
  /** Web chat: buttons shown before the first message (up to 6). */
  starter_prompts: string[];
  /** Web chat: the assistant may end an answer with a menu of options. */
  quick_replies: boolean;
  /** Web chat: sites that may use the chat, such as https://site.com or https://*.site.com; empty = only its chat page. */
  allowed_origins: string[];
  /** Web chat: refuses requests that do not come from a browser (curl, scripts, crawlers). */
  block_bots: boolean;
  /** Web chat limits; null uses the server's default (AGENT_WEB_CHAT_*). */
  messages_per_minute_per_ip: number | null;
  messages_per_hour_per_visitor: number | null;
  messages_per_day: number | null;
  active: boolean;
  connection: StepState;
}

/** Who wrote to a channel: GET /channels/{id}/contacts. `thread_id` null: the next message starts a thread. */
export interface ChannelContact {
  id: string;
  name: string;
  thread_id: string | null;
}

export interface ChannelContactPage {
  data: ChannelContact[];
  has_more: boolean;
}

/** A message received by a channel and its three steps: GET /channels/{id}/messages. */
export interface ChannelMessage {
  id: string;
  created_at: number; // seconds
  contact: { id: string; name: string };
  /** What the assistant gets; for files, only the caption until they are read. */
  text: string;
  /** null in a text message; duration in seconds, for audio; url null when the file was not kept. */
  media: { type: 'audio' | 'image' | 'document'; duration: number | null; name: string | null; url: string | null } | null;
  thread_id: string | null;
  message: StepState;
  run: { id: string | null; status: string | null; error: string | null; tool_calls: { id: string; name: string; arguments: string }[] };
  output: StepState;
  /** The voice message sent after the text; null when it was not asked for. */
  audio: StepState | null;
  can_cancel: boolean;
  can_retry: boolean;
}

/** A message sent from the playground and its run: GET /playground/messages. */
export interface PlaygroundMessage {
  run_id: string;
  thread_id: string;
  assistant_id: string | null;
  status: string;
  model: string | null;
  created_at: number; // seconds
  completed_at: number | null;
  usage: { prompt_tokens: number; completion_tokens: number; total_tokens: number };
  last_error: { code: string; message: string } | null;
  incomplete_reason: string | null;
  /** null when the thread was deleted. */
  input: { message_id?: string; text: string; input_truncated?: boolean | null; images: number; files: number; earlier_messages?: number } | null;
  tools: { count: number; failed: number; names: string[] };
  answer: string | null;
}

export interface PlaygroundMessagePage {
  data: PlaygroundMessage[];
  last_id: string | null;
  has_more: boolean;
}

/** A run that came from a program, through POST /chat or /v1: GET /api-runs. */
export interface ApiRun extends PlaygroundMessage {
  entry: 'chat' | 'v1';
  /** First 12 hex characters of the SHA-256 of the key that created it. */
  caller: string | null;
  /** The key is the playground's (a script using the key shown under Configuration). */
  playground_key: boolean;
}

/** One call of a program around an API run, or reads in a row of the same route grouped (count > 1). */
export interface ApiCall {
  at: string;
  method: string;
  /** The route's pattern, e.g. /v1/threads/{thread_id}/runs/{run_id}. */
  route: string;
  status: number | null;
  latency_ms: number | null;
  count: number;
  last_at: string | null;
  run_status: string | null;
}

export interface ApiCallList {
  data: ApiCall[];
}

/** What the server did in an API run: a call to the model or a tool. */
export interface ApiRunServerItem {
  kind: 'model' | 'tool';
  /** When it began. */
  start: string;
  /** Of a client tool, until the program sent the result; null while waiting. */
  latency_ms: number | null;
  /** Of a model call, the time to its first piece of text. */
  ttft_ms: number | null;
  model: string | null;
  prompt_tokens: number | null;
  completion_tokens: number | null;
  outcome: string | null;
  name: string | null;
  /** system, internal, flow, client or unknown. */
  tool_kind: string | null;
  waiting: boolean | null;
}

/** The calls of the program around an API run and what the server did in it, on one axis. */
export interface ApiRunTimeline {
  run_id: string;
  start: string | null;
  end: string | null;
  calls: ApiCall[];
  server: ApiRunServerItem[];
}

export interface ApiRunPage {
  data: ApiRun[];
  last_id: string | null;
  has_more: boolean;
}

export interface ChannelMessagePage {
  data: ChannelMessage[];
  last_id: string | null;
  has_more: boolean;
}

/** A curated transcription or speech model (GET /models/audio). */
export interface AudioModel {
  id: string;
  recommended: boolean;
  note: string;
}

export interface AudioModels {
  transcription: AudioModel[];
  speech: AudioModel[];
}

/** Sums of the model calls of a period or group (GET /usage/costs); costs in US$, priced at call time. */
export interface CostTotals {
  cost_usd: number;
  input_cost_usd: number;
  output_cost_usd: number;
  prompt_tokens: number;
  completion_tokens: number;
  calls: number;
  /** Calls whose model had no known price: their tokens are counted, their cost is not. */
  unpriced_calls: number;
  cost_per_million_tokens: number | null;
}

/** `id`: the model, thread or assistant (null for calls without an assistant). */
export interface CostGroup extends CostTotals {
  id: string | null;
}

export interface UsageCosts {
  total: CostTotals;
  by_model: CostGroup[];
  by_thread: CostGroup[];
  by_assistant: CostGroup[];
  /** Only the embedding calls, also in the sums above; the ids are index, search and check. */
  embeddings: { total: CostTotals; by_operation: CostGroup[] };
  /** "memory": the totals cover only the last events the server keeps. */
  store: 'memory' | 'postgres';
}

// --- Tool flows: GET /flows, /flow-connections ---

export type FlowNodeType = 'http-request' | 'postgres' | 'switch' | 'set' | 'tool-output';

export interface FlowPosition {
  x: number;
  y: number;
}

/** The Tool trigger: the function the model sees. */
export interface FlowTrigger {
  name: string;
  description: string;
  parameters: Record<string, any>;
  position?: FlowPosition | null;
}

export interface FlowGraphNode {
  id: string;
  type: FlowNodeType;
  config: Record<string, any>;
  error_port?: boolean;
  position?: FlowPosition | null;
}

/** `source_port`: "0", "1"... or "error"; the trigger is the source "trigger". */
export interface FlowGraphEdge {
  source: string;
  source_port?: string | null;
  target: string;
}

/** The draft as the editor saves it: body of POST and PUT /flows. */
export interface FlowDraft {
  name: string | null;
  trigger: FlowTrigger;
  nodes: FlowGraphNode[];
  edges: FlowGraphEdge[];
}

export interface FlowView extends FlowDraft {
  id: string;
  status: 'draft' | 'published';
  published_version: number | null;
  tool_name: string | null;
  /** The name assistants declare for this flow: the published one, the last published, or the draft's. */
  declared_name: string | null;
  /** The draft differs from the published version. */
  draft_changed: boolean;
  versions: { version: number; published_at: number }[];
  last_test_arguments: Record<string, any> | null;
  created_at: number;
  updated_at: number;
}

export interface FlowStep {
  node_id: string;
  node_type: string;
  /** Output taken: "0", "1"... or "error"; null when the node did not send msg on. */
  port: string | null;
  input: any;
  output: any;
  duration_ms: number;
  error: string | null;
}

export interface FlowExecution {
  id: string;
  flow_id: string;
  /** The published version, or "draft" for a test. */
  flow_version: number | 'draft';
  thread_id?: string;
  run_id?: string;
  tool_call_id?: string;
  status: 'success' | 'error' | 'limit';
  started_at: number;
  duration_ms: number;
  /** What the model receives. */
  result?: string;
  error?: string;
  /** Only in the detail. */
  steps?: FlowStep[];
}

export type FlowAuthType = 'none' | 'bearer' | 'basic' | 'header';
export type FlowSslMode = 'disable' | 'require' | 'verify-full';
export type FlowPgProvider = 'postgres' | 'supabase';

/** A connection: the secret is write-only, `secret_set` says whether there is one. */
export interface FlowConnection {
  id: string;
  name: string;
  type: 'http' | 'postgres';
  http: {
    base_url: string;
    auth: { type: FlowAuthType; username: string | null; header_name: string | null; secret_set: boolean };
    headers: Record<string, string>;
  } | null;
  postgres: {
    host: string;
    port: number;
    database: string;
    username: string;
    ssl_mode: FlowSslMode;
    /** Only for the screen: icon and hints. */
    provider: FlowPgProvider;
    /** Behind a pooler in transaction mode: the driver uses no server-side prepared statements. */
    transaction_pooler: boolean;
    secret_set: boolean;
  } | null;
  secret_set: boolean;
  created_at: number;
  updated_at: number;
}

export interface FlowConnectionTest {
  ok: boolean;
  /** HTTP status of an HTTP connection's test; absent (or null) for Postgres. */
  status?: number | null;
  duration_ms: number;
  error: string | null;
}

// Table viewer (GET/POST /flow-connections/{id}/schemas/...)

export type DbTableKind = 'table' | 'view' | 'materialized_view' | 'foreign_table';
export type DbFilterOp = 'eq' | 'neq' | 'lt' | 'lte' | 'gt' | 'gte' | 'contains' | 'is_null' | 'not_null';

export interface DbTable {
  name: string;
  kind: DbTableKind;
  /** From the planner statistics; null for a view or a table never analyzed. */
  estimated_rows: number | null;
}

export interface DbColumn {
  name: string;
  type: string;
  nullable: boolean;
  default: string | null;
  primary_key: boolean;
}

export interface DbStructure {
  schema: string;
  name: string;
  kind: DbTableKind;
  estimated_rows: number | null;
  columns: DbColumn[];
  foreign_keys: { name: string; columns: string[]; ref_schema: string; ref_table: string; ref_columns: string[] }[];
  indexes: { name: string; columns: string[]; unique: boolean; primary: boolean }[];
}

export interface DbFilter {
  column: string;
  op: DbFilterOp;
  value?: string;
}

export interface DbCell {
  row: number;
  column: string;
}

export interface DbRows {
  columns: string[];
  rows: Record<string, unknown>[];
  limit: number;
  offset: number;
  has_more: boolean;
  truncated_cells: DbCell[];
  duration_ms: number;
}

export interface DbQueryResult {
  columns: string[];
  rows: Record<string, unknown>[];
  truncated: boolean;
  truncated_cells: DbCell[];
  duration_ms: number;
}

// Run steps (GET /v1/threads/{thread_id}/runs/{run_id}/steps): OpenAI run steps with what the server adds

export type RunToolKind = 'flow' | 'client' | 'system' | 'internal' | 'mcp' | 'unknown';

export interface RunStepToolCall {
  id: string;
  type: 'function';
  function: { name: string; arguments: string; output?: string; output_truncated?: boolean };
  kind?: RunToolKind;
  duration_ms?: number;
  /** A flow tool: GET /flows/{flow_id}/executions/{id} has the node steps. */
  flow_execution?: { flow_id: string; id: string; status: 'success' | 'error' | 'limit'; duration_ms: number };
  /** A tool of an MCP server; `error_code` when the call failed. */
  mcp?: { server_id: string; server_label: string; error_code?: string };
}

export interface RunStep {
  id: string;
  created_at: number;
  type: 'tool_calls' | 'message_creation';
  status: 'in_progress' | 'completed' | string;
  completed_at?: number;
  step_details: { type: string; tool_calls?: RunStepToolCall[]; message_creation?: { message_id: string } };
  model?: string;
  usage?: { prompt_tokens: number; completion_tokens: number; total_tokens: number };
  latency_ms?: number;
}
