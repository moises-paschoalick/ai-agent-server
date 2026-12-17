import { AssistantForm, AssistantProposal } from '../types';
import { AssistantBodyResult, fromAssistantForm } from './mappers';

/** OpenAI keeps an assistant's description to 512 characters; what the assistant will do is longer at times. */
export const DESCRIPTION_LIMIT = 512;

export type ToolOrigin = 'new' | 'flow' | 'system';

/** Where a proposed tool comes from: a published flow, a tool that runs on the server, or a new client tool. */
export function toolOrigin(name: string, systemNames: string[], flowNames: string[]): ToolOrigin {
  if (flowNames.includes(name)) return 'flow';
  if (systemNames.includes(name)) return 'system';
  return 'new';
}

/** The proposal without the tool `name`. */
export function withoutTool(proposal: AssistantProposal, name: string): AssistantProposal {
  return { ...proposal, tools: proposal.tools.filter((t) => t.function.name !== name) };
}

/**
 * Body of POST /v1/assistants from the onboarding: the form (what it will do becomes the description, cut to the limit)
 * plus the instructions and tools of the proposal, or none of them when starting blank.
 */
export function onboardingBody(form: AssistantForm, proposal: AssistantProposal | null): AssistantBodyResult {
  if (form.name.trim() === '') return { ok: false, field: 'name', message: 'name is required' };
  const result = fromAssistantForm({
    ...form,
    description: form.description.trim().slice(0, DESCRIPTION_LIMIT),
    tools: JSON.stringify(proposal?.tools ?? []),
  });
  if (result.ok === false) return result;
  return { ok: true, body: { ...result.body, instructions: proposal?.instructions ?? null } };
}
