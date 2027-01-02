import { useState } from 'react';
import { ExternalLink, Globe, RotateCw, Search } from 'lucide-react';
import type { PageBlock, PageInlineNode, RenderedPage } from '../types';

interface LiveWebViewProps {
  url: string;
  page: RenderedPage | undefined;
  loading: boolean;
  isIncognito: boolean;
  wideLayout?: boolean;
  onNavigate: (url: string) => void;
  onRetry: () => void;
  onGoHome: () => void;
}

export function LiveWebView({
  url,
  page,
  loading,
  isIncognito,
  wideLayout = false,
  onNavigate,
  onRetry,
  onGoHome,
}: LiveWebViewProps) {
  const [searchDraft, setSearchDraft] = useState('');
  const subtle = isIncognito ? 'text-slate-400' : 'text-slate-500 dark:text-slate-400';
  const surface = isIncognito
    ? 'bg-slate-900 border-slate-800'
    : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800';
  const linkColor = isIncognito
    ? 'text-blue-400 hover:text-blue-300'
    : 'text-blue-700 dark:text-blue-400 hover:underline';

  if (loading && !page) {
    return (
      <div className="flex-1 w-full max-w-4xl mx-auto px-5 sm:px-8 py-8 space-y-6 animate-pulse">
        <div className="space-y-3">
          <div className={`h-4 w-36 rounded ${isIncognito ? 'bg-slate-800' : 'bg-slate-200 dark:bg-slate-800'}`} />
          <div className={`h-8 w-3/4 rounded ${isIncognito ? 'bg-slate-800' : 'bg-slate-200 dark:bg-slate-800'}`} />
          <div className={`h-4 w-full rounded ${isIncognito ? 'bg-slate-800' : 'bg-slate-200 dark:bg-slate-800'}`} />
        </div>
        <div className={`h-52 w-full rounded-xl ${isIncognito ? 'bg-slate-800' : 'bg-slate-200 dark:bg-slate-800'}`} />
        <div className="space-y-2.5">
          <div className={`h-4 w-full rounded ${isIncognito ? 'bg-slate-800' : 'bg-slate-200 dark:bg-slate-800'}`} />
          <div className={`h-4 w-11/12 rounded ${isIncognito ? 'bg-slate-800' : 'bg-slate-200 dark:bg-slate-800'}`} />
          <div className={`h-4 w-4/5 rounded ${isIncognito ? 'bg-slate-800' : 'bg-slate-200 dark:bg-slate-800'}`} />
        </div>
      </div>
    );
  }

  if (!page) {
    return null;
  }

  if (page.kind === 'error') {
    const isGoogleHomeBlock = /(?:^|\.)google\.[a-z.]{2,6}$/i.test(page.host);
    return (
      <div className="flex-1 flex items-center justify-center px-5 py-12">
        <div className={`max-w-lg w-full rounded-2xl border p-6 sm:p-8 text-center space-y-4 ${surface}`}>
          <div className={`mx-auto w-11 h-11 rounded-full flex items-center justify-center ${isIncognito ? 'bg-slate-800 text-slate-300' : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'}`}>
            <Globe className="w-5 h-5" />
          </div>
          <div className="space-y-1.5">
            <h2 className="text-lg font-semibold break-words">{page.title || page.host || 'Unable to load page'}</h2>
            <p className={`text-sm leading-relaxed ${subtle}`}>{page.error}</p>
          </div>
          {isGoogleHomeBlock && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const q = searchDraft.trim();
                if (q) {
                  onNavigate(q);
                  setSearchDraft('');
                }
              }}
              className="pt-1"
            >
              <div
                className={`flex items-center gap-2 h-10 px-3.5 rounded-full border ${
                  isIncognito
                    ? 'bg-slate-950 border-slate-700 focus-within:border-blue-400'
                    : 'bg-slate-50 dark:bg-slate-950 border-slate-300 dark:border-slate-700 focus-within:border-blue-600'
                }`}
              >
                <Search className={`w-4 h-4 shrink-0 ${subtle}`} />
                <input
                  type="text"
                  value={searchDraft}
                  onChange={(e) => setSearchDraft(e.target.value)}
                  placeholder="Search the web directly inside Osei Browser..."
                  className="w-full bg-transparent text-sm focus:outline-none placeholder:text-slate-400"
                />
              </div>
            </form>
          )}
          <div className="flex flex-wrap items-center justify-center gap-2.5 pt-2">
            {page.blockedBySite && (page.finalUrl || url).startsWith('http') && (
              <a
                href={page.finalUrl || url}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1.5 px-4 py-2 text-sm font-medium rounded-lg bg-blue-700 text-white hover:bg-blue-800 cursor-pointer"
              >
                <ExternalLink className="w-4 h-4" />
                <span>Open in Browser Tab</span>
              </a>
            )}
            <button
              type="button"
              onClick={onRetry}
              className={`inline-flex items-center gap-1.5 px-4 py-2 text-sm font-medium rounded-lg cursor-pointer ${
                page.blockedBySite
                  ? isIncognito
                    ? 'border border-slate-700 hover:bg-slate-800'
                    : 'border border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800'
                  : 'bg-blue-700 text-white hover:bg-blue-800'
              }`}
            >
              <RotateCw className="w-4 h-4" />
              <span>Retry</span>
            </button>
            <button
              type="button"
              onClick={onGoHome}
              className={`px-4 py-2 text-sm font-medium rounded-lg border cursor-pointer ${
                isIncognito
                  ? 'border-slate-700 hover:bg-slate-800'
                  : 'border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800'
              }`}
            >
              Back to Home
            </button>
          </div>
        </div>
      </div>
    );
  }

  if (page.kind === 'search') {
    return (
      <div className="flex-1 w-full max-w-3xl mx-auto px-5 sm:px-8 py-6 space-y-6">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const q = searchDraft.trim();
            if (q) {
              onNavigate(q);
              setSearchDraft('');
            }
          }}
          className="space-y-2"
        >
          <div
            className={`flex items-center gap-2.5 h-11 px-4 rounded-full border ${
              isIncognito
                ? 'bg-slate-900 border-slate-700 focus-within:border-blue-400'
                : 'bg-slate-50 dark:bg-slate-950 border-slate-300 dark:border-slate-700 focus-within:border-blue-600'
            }`}
          >
            <Search className={`w-4 h-4 shrink-0 ${subtle}`} />
            <input
              type="text"
              value={searchDraft}
              onChange={(e) => setSearchDraft(e.target.value)}
              placeholder={page.searchQuery || 'Search the web'}
              className="w-full bg-transparent text-sm focus:outline-none placeholder:text-slate-400"
            />
          </div>
          <p className={`text-xs px-2 ${subtle}`}>
            Showing {page.searchResults.length} live results for &ldquo;{page.searchQuery}&rdquo;
            {page.searchEngineUsed ? ` via ${page.searchEngineUsed}` : ''}
          </p>
        </form>

        <div className="divide-y divide-slate-200 dark:divide-slate-800">
          {page.searchResults.map((result) => (
            <article key={result.url} className="py-4 space-y-1">
              <div className={`text-xs font-mono truncate ${subtle}`}>{result.host}</div>
              <button
                type="button"
                onClick={() => onNavigate(result.url)}
                className={`text-left text-base font-semibold leading-snug cursor-pointer ${linkColor}`}
              >
                {result.title}
              </button>
              {result.snippet && (
                <p className={`text-sm leading-relaxed ${isIncognito ? 'text-slate-300' : 'text-slate-600 dark:text-slate-300'}`}>
                  {result.snippet}
                </p>
              )}
            </article>
          ))}
        </div>
      </div>
    );
  }

  return (
    <div className="flex-1 w-full">
      {/* Live Site Sub-Header */}
      {page.navLinks.length > 0 && (
        <div
          className={`border-b px-5 sm:px-8 py-2 overflow-x-auto flex items-center gap-4 text-xs ${
            isIncognito ? 'border-slate-800 bg-slate-900/60' : 'border-slate-200 dark:border-slate-800 bg-slate-50/80 dark:bg-slate-950/40'
          }`}
        >
          <span className={`font-semibold whitespace-nowrap shrink-0 ${isIncognito ? 'text-slate-200' : 'text-slate-800 dark:text-slate-200'}`}>
            {page.siteName || page.host}
          </span>
          {page.navLinks.map((nav) => (
            <button
              key={nav.href}
              type="button"
              onClick={() => onNavigate(nav.href)}
              className={`whitespace-nowrap shrink-0 cursor-pointer ${linkColor}`}
            >
              {nav.text}
            </button>
          ))}
        </div>
      )}

      {/* Main Live Content */}
      <article className={`${wideLayout ? 'max-w-6xl' : 'max-w-4xl'} mx-auto px-5 sm:px-8 py-7 space-y-6`}>
        <header className="space-y-3 border-b border-slate-200 dark:border-slate-800 pb-5">
          <div className="flex items-center gap-2 text-xs">
            {page.faviconUrl && (
              <img
                src={page.faviconUrl}
                alt=""
                referrerPolicy="no-referrer"
                onError={(e) => {
                  e.currentTarget.style.display = 'none';
                }}
                className="w-4 h-4 rounded-xs object-contain shrink-0"
              />
            )}
            <span className={`font-medium truncate ${subtle}`}>
              {page.siteName ? `${page.siteName} · ${page.host}` : page.host}
            </span>
          </div>

          <h1 className="text-2xl sm:text-3xl font-bold tracking-tight leading-tight">
            {page.title}
          </h1>

          {page.description && (
            <p className={`text-sm sm:text-base leading-relaxed ${isIncognito ? 'text-slate-300' : 'text-slate-600 dark:text-slate-300'}`}>
              {page.description}
            </p>
          )}
        </header>

        {page.heroImageUrl && !page.blocks.some((b) => b.type === 'image' && b.src === page.heroImageUrl) && (
          <div className="overflow-hidden rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-100 dark:bg-slate-800">
            <img
              src={page.heroImageUrl}
              alt={page.title}
              referrerPolicy="no-referrer"
              onError={(e) => {
                e.currentTarget.parentElement?.remove();
              }}
              className="w-full max-h-[380px] object-cover"
            />
          </div>
        )}

        {page.blocks.length === 0 ? (
          <div className={`rounded-2xl border p-6 space-y-4 ${surface}`}>
            <div className="space-y-1.5">
              <h2 className="text-base font-semibold">Interactive web application</h2>
              <p className={`text-sm leading-relaxed ${subtle}`}>
                {page.title || page.host} renders its workspace interactively using client-side JavaScript. Open it directly in a browser window for the full interactive experience, or install the native Android APK where it loads directly inside WebView.
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2.5">
              {(page.finalUrl || url).startsWith('http') && (
                <a
                  href={page.finalUrl || url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1.5 px-4 py-2 text-sm font-medium rounded-lg bg-blue-700 text-white hover:bg-blue-800 cursor-pointer"
                >
                  <ExternalLink className="w-4 h-4" />
                  <span>Open {page.siteName || page.title || 'App'} in Browser Tab</span>
                </a>
              )}
              <button
                type="button"
                onClick={onRetry}
                className={`inline-flex items-center gap-1.5 px-4 py-2 text-sm font-medium rounded-lg border cursor-pointer ${
                  isIncognito
                    ? 'border-slate-700 hover:bg-slate-800'
                    : 'border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800'
                }`}
              >
                <RotateCw className="w-4 h-4" />
                <span>Reload</span>
              </button>
              <button
                type="button"
                onClick={onGoHome}
                className={`px-4 py-2 text-sm font-medium rounded-lg border cursor-pointer ${
                  isIncognito
                    ? 'border-slate-700 hover:bg-slate-800'
                    : 'border-slate-300 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800'
                }`}
              >
                Back to Home
              </button>
            </div>
          </div>
        ) : (
          <div className="space-y-4">
            {page.blocks.map((block, index) => (
              <BlockRenderer
                key={`${block.type}-${index}`}
                block={block}
                isIncognito={isIncognito}
                onNavigate={onNavigate}
              />
            ))}
          </div>
        )}
      </article>
    </div>
  );
}

function InlineRenderer({
  nodes,
  isIncognito,
  onNavigate,
}: {
  nodes: PageInlineNode[];
  isIncognito: boolean;
  onNavigate: (url: string) => void;
}) {
  const linkColor = isIncognito
    ? 'text-blue-400 hover:text-blue-300 underline decoration-blue-400/50'
    : 'text-blue-700 dark:text-blue-400 hover:underline';

  return (
    <>
      {nodes.map((node, i) => {
        if (node.type === 'bold') return <strong key={i} className="font-semibold">{node.text}</strong>;
        if (node.type === 'italic') return <em key={i} className="italic">{node.text}</em>;
        if (node.type === 'code') {
          return (
            <code
              key={i}
              className={`px-1.5 py-0.5 rounded font-mono text-[0.9em] ${
                isIncognito ? 'bg-slate-800 text-slate-200' : 'bg-slate-100 dark:bg-slate-800 text-slate-800 dark:text-slate-200'
              }`}
            >
              {node.text}
            </code>
          );
        }
        if (node.type === 'link') {
          return (
            <button
              key={i}
              type="button"
              onClick={() => onNavigate(node.href)}
              className={`inline text-left cursor-pointer ${linkColor}`}
            >
              {node.text}
            </button>
          );
        }
        return <span key={i}>{node.text}</span>;
      })}
    </>
  );
}

function BlockRenderer({
  block,
  isIncognito,
  onNavigate,
}: {
  block: PageBlock;
  isIncognito: boolean;
  onNavigate: (url: string) => void;
}) {
  const bodyText = isIncognito ? 'text-slate-200' : 'text-slate-700 dark:text-slate-200';
  const subtle = isIncognito ? 'text-slate-400' : 'text-slate-500 dark:text-slate-400';

  switch (block.type) {
    case 'heading': {
      const cls =
        block.level === 1
          ? 'text-2xl font-bold pt-3'
          : block.level === 2
            ? 'text-xl font-semibold pt-3'
            : block.level === 3
              ? 'text-lg font-semibold pt-2'
              : 'text-base font-semibold pt-2';
      return <h2 className={cls}>{block.text}</h2>;
    }
    case 'paragraph':
      return (
        <p className={`text-[0.96em] leading-7 ${bodyText}`}>
          <InlineRenderer nodes={block.inlines} isIncognito={isIncognito} onNavigate={onNavigate} />
        </p>
      );
    case 'list': {
      const ListTag = block.ordered ? 'ol' : 'ul';
      const listCls = block.ordered ? 'list-decimal' : 'list-disc';
      return (
        <ListTag className={`${listCls} pl-6 space-y-1.5 text-[0.95em] leading-6 ${bodyText}`}>
          {block.items.map((item, idx) => (
            <li key={idx}>
              <InlineRenderer nodes={item} isIncognito={isIncognito} onNavigate={onNavigate} />
            </li>
          ))}
        </ListTag>
      );
    }
    case 'blockquote':
      return (
        <blockquote
          className={`border-l-4 pl-4 py-1 italic text-[0.95em] leading-relaxed ${
            isIncognito ? 'border-blue-500 text-slate-300' : 'border-blue-600 text-slate-600 dark:text-slate-300'
          }`}
        >
          {block.text}
        </blockquote>
      );
    case 'code':
      return (
        <pre className="rounded-xl bg-slate-950 text-slate-100 p-4 text-xs sm:text-sm font-mono overflow-x-auto leading-relaxed">
          <code>{block.text}</code>
        </pre>
      );
    case 'image':
      return (
        <figure className="space-y-1.5">
          <img
            src={block.src}
            alt={block.alt}
            referrerPolicy="no-referrer"
            onError={(e) => {
              e.currentTarget.parentElement?.remove();
            }}
            className="max-w-full max-h-[420px] rounded-xl object-cover border border-slate-200 dark:border-slate-800"
          />
          {block.alt && <figcaption className={`text-xs ${subtle}`}>{block.alt}</figcaption>}
        </figure>
      );
    case 'linkCard':
      return (
        <button
          type="button"
          onClick={() => onNavigate(block.href)}
          className={`w-full text-left rounded-xl border p-4 transition-colors flex items-start gap-4 cursor-pointer ${
            isIncognito
              ? 'border-slate-800 bg-slate-900/70 hover:bg-slate-800/80'
              : 'border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800/60'
          }`}
        >
          {block.image && (
            <img
              src={block.image}
              alt=""
              referrerPolicy="no-referrer"
              onError={(e) => {
                e.currentTarget.style.display = 'none';
              }}
              className="w-24 h-16 sm:w-28 sm:h-20 rounded-lg object-cover shrink-0 bg-slate-200 dark:bg-slate-800"
            />
          )}
          <div className="min-w-0 flex-1 space-y-1">
            {block.host && <div className={`text-xs font-mono truncate ${subtle}`}>{block.host}</div>}
            <div className={`text-base font-semibold leading-snug ${isIncognito ? 'text-blue-400' : 'text-blue-700 dark:text-blue-400'}`}>
              {block.title}
            </div>
            {block.description && (
              <p className={`text-xs sm:text-sm line-clamp-2 leading-relaxed ${isIncognito ? 'text-slate-300' : 'text-slate-600 dark:text-slate-300'}`}>
                {block.description}
              </p>
            )}
          </div>
        </button>
      );
  }
}
