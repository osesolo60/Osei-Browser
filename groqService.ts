import type { AiModeTask, AiPageContext, AiSource } from './src/types';

const GROQ_CHAT_COMPLETIONS_URL = 'https://api.groq.com/openai/v1/chat/completions';
const DEFAULT_GROQ_MODEL = 'openai/gpt-oss-120b';
const REQUEST_TIMEOUT_MS = 25000;
const MAX_HISTORY_TURNS = 6;
const MAX_HISTORY_CHARS = 4000;
const MAX_PAGE_TEXT_CHARS = 12000;

export interface GroqHistoryTurn {
  question: string;
  answer?: string;
}

export interface GroqChatRequest {
  query: string;
  history: GroqHistoryTurn[];
  mode?: AiModeTask;
  pageContext?: AiPageContext;
}

export interface GroqChatResponse {
  answer: string;
  sources: AiSource[];
  model: string;
}

export class GroqServiceError extends Error {
  readonly statusCode: number;

  constructor(message: string, statusCode: number) {
    super(message);
    this.name = 'GroqServiceError';
    this.statusCode = statusCode;
  }
}

interface GroqMessage {
  role: 'system' | 'user' | 'assistant';
  content: string;
}

interface GroqApiResponse {
  model?: string;
  choices?: Array<{
    message?: {
      content?: string | null;
    };
  }>;
  error?: {
    message?: string;
    type?: string;
    code?: string;
  };
}

function getSafeHttpSource(pageContext?: AiPageContext): AiSource[] {
  if (!pageContext?.url) return [];
  try {
    const parsed = new URL(pageContext.url);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return [];
    return [
      {
        title: (pageContext.title || parsed.hostname).slice(0, 120),
        url: parsed.toString(),
        host: parsed.hostname.replace(/^www\./, ''),
      },
    ];
  } catch {
    return [];
  }
}

function buildSystemPrompt(mode: AiModeTask, hasPageContext: boolean): string {
  const base = [
    'You are AI Mode inside Osei Browser.',
    'Write clear, concise, helpful answers formatted in clean Markdown (short paragraphs, bullet lists, bold key terms).',
    'Never invent live web search citations, fake URLs, or claim you browsed the internet beyond any webpage text supplied in this conversation.',
  ];

  if (mode === 'summarize') {
    base.push(
      'Focus on summarizing the supplied webpage text accurately: start with a 1-2 sentence overview, then key bullet points and takeaways.'
    );
  } else if (mode === 'explain') {
    base.push(
      'Explain the topic clearly in plain language with structured sections, concrete examples, and an intuitive summary.'
    );
  } else if (mode === 'write') {
    base.push(
      'Act as a crisp writing assistant: draft, rewrite, polish, or brainstorm polished text ready to copy and use.'
    );
  }

  if (hasPageContext) {
    base.push(
      'Webpage text from the user’s currently open browser tab is provided below. Ground answers about that page strictly in the provided text and note if something is not mentioned there.'
    );
  }

  return base.join(' ');
}

function clampText(value: string, maxChars: number): string {
  const trimmed = value.trim();
  if (trimmed.length <= maxChars) return trimmed;
  return `${trimmed.slice(0, maxChars)}\n...[truncated]`;
}

function sanitizeMessages(req: GroqChatRequest): GroqMessage[] {
  const mode: AiModeTask = req.mode ?? 'chat';
  const hasPageContext = Boolean(req.pageContext?.text?.trim());
  const messages: GroqMessage[] = [
    { role: 'system', content: buildSystemPrompt(mode, hasPageContext) },
  ];

  if (req.pageContext?.text?.trim()) {
    const safeTitle = (req.pageContext.title || 'Untitled page').slice(0, 200);
    const safeUrl = (req.pageContext.url || '').slice(0, 500);
    const safeText = clampText(req.pageContext.text, MAX_PAGE_TEXT_CHARS);
    messages.push({
      role: 'user',
      content: `Context from the currently open webpage in Osei Browser:\nTitle: ${safeTitle}\nURL: ${safeUrl}\n\nPage text:\n${safeText}`,
    });
    messages.push({
      role: 'assistant',
      content: 'Understood. I have read the supplied webpage text and will base answers about this page on it.',
    });
  }

  const recentHistory = req.history.slice(-MAX_HISTORY_TURNS);
  for (const turn of recentHistory) {
    const q = turn.question?.trim();
    if (!q) continue;
    messages.push({ role: 'user', content: clampText(q, MAX_HISTORY_CHARS) });
    const a = turn.answer?.trim();
    if (a) {
      messages.push({ role: 'assistant', content: clampText(a, MAX_HISTORY_CHARS) });
    }
  }

  messages.push({ role: 'user', content: req.query.trim() });
  return messages;
}

function classifyHttpError(status: number, apiMessage?: string): GroqServiceError {
  if (status === 401 || status === 403) {
    return new GroqServiceError(
      'Groq authentication failed. Please check that your server GROQ_API_KEY is valid and active.',
      401
    );
  }
  if (status === 429) {
    return new GroqServiceError(
      'Groq rate limit reached. Please wait a moment and try again.',
      429
    );
  }
  if (status === 404 || (status === 400 && /model/i.test(apiMessage ?? ''))) {
    return new GroqServiceError(
      'The configured Groq chat model is currently unavailable or unsupported. Please check GROQ_MODEL on the server.',
      502
    );
  }
  if (status === 400) {
    return new GroqServiceError(
      'Groq could not process that request. Try shortening or rephrasing your prompt.',
      400
    );
  }
  if (status >= 500) {
    return new GroqServiceError(
      'Groq is temporarily experiencing a server issue. Please try again shortly.',
      502
    );
  }
  return new GroqServiceError(
    'Groq returned an unexpected error. Please try again.',
    502
  );
}

/**
 * Sends a server-side chat completion request to Groq using GROQ_API_KEY.
 * The API key is read exclusively on the server and is never returned or logged.
 */
export async function runGroqChat(request: GroqChatRequest): Promise<GroqChatResponse> {
  const apiKey = process.env.GROQ_API_KEY?.trim();
  if (!apiKey) {
    throw new GroqServiceError(
      'AI Mode is not configured yet. Add the GROQ_API_KEY secret in your server settings (Settings > Secrets) to enable Groq AI.',
      503
    );
  }

  const configuredModel = process.env.GROQ_MODEL?.trim() || DEFAULT_GROQ_MODEL;
  const messages = sanitizeMessages(request);

  let response: Response;
  try {
    response = await fetch(GROQ_CHAT_COMPLETIONS_URL, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${apiKey}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        model: configuredModel,
        messages,
        temperature: request.mode === 'summarize' ? 0.3 : 0.6,
        max_completion_tokens: 1500,
      }),
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
  } catch (err) {
    if (err instanceof Error && (err.name === 'TimeoutError' || err.name === 'AbortError')) {
      throw new GroqServiceError(
        'The request to Groq timed out. Please check your connection and try again.',
        504
      );
    }
    throw new GroqServiceError(
      'Could not connect to Groq due to a network error. Please try again.',
      502
    );
  }

  const payload = (await response.json().catch(() => null)) as GroqApiResponse | null;
  if (!response.ok) {
    throw classifyHttpError(response.status, payload?.error?.message);
  }

  const content = payload?.choices?.[0]?.message?.content?.trim();
  if (!content) {
    throw new GroqServiceError(
      'Groq returned an empty response. Please try rephrasing your question.',
      502
    );
  }

  return {
    answer: content,
    model: payload?.model || configuredModel,
    sources: getSafeHttpSource(request.pageContext),
  };
}
