import { FormEvent, useState } from 'react';
import { ArrowUp, ExternalLink, FileText, Mic, Plus, RotateCw, Sparkles, X } from 'lucide-react';
import type { AiModeTask, AiPageContext, AiTurn } from '../types';

interface ActivePageSummary {
  title: string;
  url: string;
  host: string;
}

interface AiModeViewProps {
  turns: AiTurn[];
  isIncognito: boolean;
  activePage?: ActivePageSummary;
  attachedPage?: AiPageContext | null;
  onDetachPage?: () => void;
  onSummarizePage?: () => void;
  onAsk: (question: string, mode?: AiModeTask) => void;
  onNewChat: () => void;
  onOpenUrl: (url: string) => void;
  onVoiceStart: () => void;
  onBackHome: () => void;
}

const STARTER_PROMPTS: Array<{ label: string; prompt: string; mode: AiModeTask }> = [
  {
    label: 'Explain a topic',
    prompt: 'Explain how HTTPS certificates protect browsing in plain language',
    mode: 'explain',
  },
  {
    label: 'Writing help',
    prompt: 'Draft a polite, concise email following up on a project proposal',
    mode: 'write',
  },
  {
    label: 'Compare options',
    prompt: 'Compare Kotlin Multiplatform and Flutter briefly for a mobile app',
    mode: 'explain',
  },
  {
    label: 'Privacy checklist',
    prompt: 'Give me practical privacy habits for mobile web browsing',
    mode: 'chat',
  },
];

export function AiModeView({
  turns,
  isIncognito,
  activePage,
  attachedPage,
  onDetachPage,
  onSummarizePage,
  onAsk,
  onNewChat,
  onOpenUrl,
  onVoiceStart,
  onBackHome,
}: AiModeViewProps) {
  const [input, setInput] = useState('');
  const busy = turns.some((t) => t.loading);

  const subtle = isIncognito ? 'text-slate-400' : 'text-slate-500 dark:text-slate-400';
  const cardSurface = isIncognito
    ? 'bg-slate-900 border-slate-800'
    : 'bg-slate-50 dark:bg-slate-900/70 border-slate-200 dark:border-slate-800';

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    const cleaned = input.trim();
    if (!cleaned || busy) return;
    setInput('');
    onAsk(cleaned, 'chat');
  };

  return (
    <div className="flex-1 flex flex-col w-full max-w-3xl mx-auto px-5 sm:px-8 py-6 gap-6">
      <div className="flex items-center justify-between gap-3 border-b border-slate-200 dark:border-slate-800 pb-4">
        <div className="flex items-center gap-2.5">
          <div className="w-8 h-8 rounded-lg bg-blue-700 text-white flex items-center justify-center shrink-0">
            <Sparkles className="w-4 h-4" />
          </div>
          <div>
            <h1 className="text-base font-semibold leading-tight">AI Mode</h1>
            <p className={`text-xs ${subtle}`}>
              Powered by Groq for explanations, writing help &amp; page summaries
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          {turns.length > 0 && (
            <button
              type="button"
              onClick={onNewChat}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg border cursor-pointer ${
                isIncognito
                  ? 'border-slate-700 hover:bg-slate-800'
                  : 'border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800'
              }`}
            >
              <Plus className="w-3.5 h-3.5" />
              <span>New Chat</span>
            </button>
          )}
          <button
            type="button"
            onClick={onBackHome}
            className="text-xs font-medium text-blue-700 dark:text-blue-400 hover:underline cursor-pointer"
          >
            Home
          </button>
        </div>
      </div>

      {activePage && onSummarizePage && (
        <div
          className={`flex flex-wrap items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5 text-xs ${
            isIncognito
              ? 'border-slate-800 bg-slate-900/90'
              : 'border-blue-200 dark:border-blue-900/60 bg-blue-50/70 dark:bg-blue-950/30'
          }`}
        >
          <div className="flex items-center gap-2 min-w-0">
            <FileText className="w-4 h-4 text-blue-700 dark:text-blue-400 shrink-0" />
            <div className="min-w-0">
              <div className="font-medium truncate">{activePage.title || activePage.host}</div>
              <div className={`${subtle} truncate`}>{activePage.host}</div>
            </div>
          </div>
          <button
            type="button"
            disabled={busy}
            onClick={onSummarizePage}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-blue-700 hover:bg-blue-800 disabled:opacity-50 text-white font-medium shrink-0 cursor-pointer transition-colors"
          >
            <Sparkles className="w-3.5 h-3.5" />
            <span>Summarize this page</span>
          </button>
        </div>
      )}

      {attachedPage && onDetachPage && (
        <div
          className={`flex items-center justify-between gap-2 rounded-lg border px-3 py-1.5 text-xs ${
            isIncognito
              ? 'border-slate-800 bg-slate-900 text-slate-300'
              : 'border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-900 text-slate-700 dark:text-slate-300'
          }`}
        >
          <span className="truncate">
            Context attached: <strong>{attachedPage.title || attachedPage.url}</strong>
          </span>
          <button
            type="button"
            onClick={onDetachPage}
            aria-label="Remove attached webpage context"
            className="p-0.5 rounded hover:bg-slate-200 dark:hover:bg-slate-800 cursor-pointer shrink-0"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        </div>
      )}

      {turns.length === 0 ? (
        <div className="flex-1 flex flex-col items-center justify-center text-center py-8 space-y-6">
          <div className="space-y-2 max-w-md">
            <h2 className="text-xl sm:text-2xl font-semibold tracking-tight">
              How can I help you read or write?
            </h2>
            <p className={`text-sm leading-relaxed ${subtle}`}>
              Ask a follow-up question, explain a topic, draft text, or summarize the webpage open in your tab. Tap the microphone to speak.
            </p>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 w-full max-w-xl">
            {STARTER_PROMPTS.map((item) => (
              <button
                key={item.prompt}
                type="button"
                disabled={busy}
                onClick={() => onAsk(item.prompt, item.mode)}
                className={`text-left text-xs sm:text-sm p-3.5 rounded-xl border transition-colors cursor-pointer disabled:opacity-50 space-y-1 ${
                  isIncognito
                    ? 'border-slate-800 bg-slate-900 hover:bg-slate-800 text-slate-200'
                    : 'border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800/70 text-slate-800 dark:text-slate-200'
                }`}
              >
                <div className="text-[11px] font-semibold uppercase tracking-wide text-blue-700 dark:text-blue-400">
                  {item.label}
                </div>
                <div>{item.prompt}</div>
              </button>
            ))}
          </div>
        </div>
      ) : (
        <div className="flex-1 space-y-7">
          {turns.map((turn) => (
            <div key={turn.id} className="space-y-3">
              <div className="flex justify-end">
                <div className="max-w-[85%] rounded-2xl rounded-tr-sm bg-blue-700 text-white px-4 py-2.5 text-sm leading-relaxed">
                  {turn.question}
                </div>
              </div>

              {turn.loading ? (
                <div className={`rounded-2xl border p-5 space-y-2.5 animate-pulse ${cardSurface}`}>
                  <div className="flex items-center gap-2 text-xs font-medium text-blue-700 dark:text-blue-400">
                    <Sparkles className="w-3.5 h-3.5" />
                    <span>
                      {turn.mode === 'summarize'
                        ? 'Summarizing webpage with Groq...'
                        : 'Thinking with Groq...'}
                    </span>
                  </div>
                  <div className="h-3.5 w-11/12 rounded bg-slate-200 dark:bg-slate-800" />
                  <div className="h-3.5 w-4/5 rounded bg-slate-200 dark:bg-slate-800" />
                  <div className="h-3.5 w-2/3 rounded bg-slate-200 dark:bg-slate-800" />
                </div>
              ) : turn.error ? (
                <div className="rounded-2xl border border-red-300 dark:border-red-900 bg-red-50 dark:bg-red-950/30 p-4 space-y-2">
                  <p className="text-sm text-red-800 dark:text-red-200">{turn.error}</p>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => onAsk(turn.question, turn.mode)}
                    className="inline-flex items-center gap-1.5 text-xs font-medium text-red-700 dark:text-red-300 hover:underline cursor-pointer disabled:opacity-50"
                  >
                    <RotateCw className="w-3.5 h-3.5" />
                    <span>Retry</span>
                  </button>
                </div>
              ) : (
                <div className={`rounded-2xl border p-5 space-y-4 ${cardSurface}`}>
                  <div className="space-y-2.5 text-sm leading-7">
                    <SafeMarkdown text={turn.answer ?? ''} isIncognito={isIncognito} />
                  </div>

                  {turn.sources.length > 0 && (
                    <div className="pt-3 border-t border-slate-200 dark:border-slate-800 space-y-2">
                      <div className={`text-xs font-semibold ${subtle}`}>Page context</div>
                      <div className="flex flex-wrap gap-2">
                        {turn.sources.map((src) => (
                          <button
                            key={src.url}
                            type="button"
                            onClick={() => onOpenUrl(src.url)}
                            className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-xs max-w-full cursor-pointer transition-colors ${
                              isIncognito
                                ? 'border-slate-700 bg-slate-950 hover:bg-slate-800 text-blue-400'
                                : 'border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950 hover:bg-blue-50 dark:hover:bg-slate-800 text-blue-700 dark:text-blue-400'
                            }`}
                          >
                            <ExternalLink className="w-3 h-3 shrink-0" />
                            <span className="truncate max-w-[200px]">{src.title || src.host}</span>
                          </button>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {/* Persistent Follow-Up Bar */}
      <form onSubmit={handleSubmit} className="pt-2 sticky bottom-0">
        <div
          className={`flex items-center gap-2 h-12 pl-4 pr-2 rounded-full border shadow-xs ${
            isIncognito
              ? 'bg-slate-900 border-slate-700 focus-within:border-blue-400'
              : 'bg-white dark:bg-slate-950 border-slate-300 dark:border-slate-700 focus-within:border-blue-600'
          }`}
        >
          <input
            type="text"
            value={input}
            onChange={(e) => setInput(e.target.value)}
            placeholder={turns.length > 0 ? 'Ask a follow-up question...' : 'Ask AI Mode anything...'}
            className="w-full min-w-0 bg-transparent text-sm focus:outline-none placeholder:text-slate-400"
          />
          <button
            type="button"
            onClick={onVoiceStart}
            aria-label="Voice search"
            title="Voice search"
            className={`w-8 h-8 rounded-full flex items-center justify-center shrink-0 cursor-pointer transition-colors ${
              isIncognito ? 'hover:bg-slate-800 text-slate-300' : 'hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300'
            }`}
          >
            <Mic className="w-4 h-4" />
          </button>
          <button
            type="submit"
            disabled={!input.trim() || busy}
            aria-label="Ask AI Mode"
            className="w-8 h-8 rounded-full bg-blue-700 hover:bg-blue-800 disabled:opacity-40 text-white flex items-center justify-center shrink-0 cursor-pointer"
          >
            <ArrowUp className="w-4 h-4" />
          </button>
        </div>
      </form>
    </div>
  );
}

/**
 * Minimal, XSS-safe Markdown renderer using pure React JSX (zero dangerouslySetInnerHTML).
 */
function SafeMarkdown({ text, isIncognito }: { text: string; isIncognito: boolean }) {
  const lines = text.split(/\r?\n/);
  const elements: React.ReactNode[] = [];
  let listItems: string[] = [];
  let ordered = false;

  const flushList = (keyBase: string) => {
    if (listItems.length === 0) return;
    const Tag = ordered ? 'ol' : 'ul';
    const cls = ordered ? 'list-decimal' : 'list-disc';
    elements.push(
      <Tag key={keyBase} className={`${cls} pl-5 space-y-1`}>
        {listItems.map((item, idx) => (
          <li key={idx}>
            <InlineMd text={item} isIncognito={isIncognito} />
          </li>
        ))}
      </Tag>
    );
    listItems = [];
  };

  lines.forEach((rawLine, idx) => {
    const line = rawLine.trim();
    if (!line) {
      flushList(`list-${idx}`);
      return;
    }

    const bulletMatch = line.match(/^[-*•]\s+(.*)$/);
    const numMatch = line.match(/^\d+\.\s+(.*)$/);
    if (bulletMatch) {
      if (listItems.length > 0 && ordered) flushList(`list-${idx}`);
      ordered = false;
      listItems.push(bulletMatch[1]);
      return;
    }
    if (numMatch) {
      if (listItems.length > 0 && !ordered) flushList(`list-${idx}`);
      ordered = true;
      listItems.push(numMatch[1]);
      return;
    }

    flushList(`list-${idx}`);

    const headingMatch = line.match(/^(#{1,4})\s+(.*)$/);
    if (headingMatch) {
      elements.push(
        <h3 key={`h-${idx}`} className="text-base font-semibold pt-2">
          <InlineMd text={headingMatch[2]} isIncognito={isIncognito} />
        </h3>
      );
      return;
    }

    elements.push(
      <p key={`p-${idx}`}>
        <InlineMd text={line} isIncognito={isIncognito} />
      </p>
    );
  });

  flushList('list-end');
  return <>{elements}</>;
}

function InlineMd({ text, isIncognito }: { text: string; isIncognito: boolean }) {
  const parts = text.split(/(\*\*[^*]+\*\*|`[^`]+`|\*[^*]+\*)/g);
  return (
    <>
      {parts.map((part, i) => {
        if (part.startsWith('**') && part.endsWith('**')) {
          return <strong key={i} className="font-semibold">{part.slice(2, -2)}</strong>;
        }
        if (part.startsWith('`') && part.endsWith('`')) {
          return (
            <code
              key={i}
              className={`px-1 py-0.5 rounded font-mono text-[0.9em] ${
                isIncognito ? 'bg-slate-800 text-slate-200' : 'bg-slate-200/80 dark:bg-slate-800 text-slate-800 dark:text-slate-200'
              }`}
            >
              {part.slice(1, -1)}
            </code>
          );
        }
        if (part.startsWith('*') && part.endsWith('*') && part.length > 2) {
          return <em key={i} className="italic">{part.slice(1, -1)}</em>;
        }
        return <span key={i}>{part}</span>;
      })}
    </>
  );
}
