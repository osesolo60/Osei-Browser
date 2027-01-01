import { useEffect, useMemo, useState } from 'react';
import { Check, Copy, Download, FileCode2, Search } from 'lucide-react';
import { AndroidFileEntry, AndroidFilesPayload } from '../types';
import { formatBytes } from '../utils/url';

interface SourceExplorerProps {
  onDownloadZip: () => void;
  downloadingZip: boolean;
}

export function SourceExplorer({ onDownloadZip, downloadingZip }: SourceExplorerProps) {
  const [payload, setPayload] = useState<AndroidFilesPayload | null>(null);
  const [loadingList, setLoadingList] = useState(true);
  const [listError, setListError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [selectedCategory, setSelectedCategory] = useState('All');
  const [selectedPath, setSelectedPath] = useState<string>('');
  const [fileContent, setFileContent] = useState<string>('');
  const [fileMeta, setFileMeta] = useState<{ lines: number; size: number } | null>(null);
  const [loadingFile, setLoadingFile] = useState(false);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    let active = true;
    setLoadingList(true);
    fetch('/api/android-files')
      .then(async (res) => {
        if (!res.ok) throw new Error('Could not load Android source files.');
        return res.json() as Promise<AndroidFilesPayload>;
      })
      .then((data) => {
        if (!active) return;
        setPayload(data);
        const preferred =
          data.files.find((f) => f.path.endsWith('BrowserViewModel.kt')) ??
          data.files.find((f) => f.path.endsWith('OseiWebViewFactory.kt')) ??
          data.files[0];
        if (preferred) setSelectedPath(preferred.path);
      })
      .catch((err) => {
        if (!active) return;
        setListError(err instanceof Error ? err.message : 'Failed to load files.');
      })
      .finally(() => {
        if (active) setLoadingList(false);
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!selectedPath) return;
    let active = true;
    setLoadingFile(true);
    fetch(`/api/android-file?path=${encodeURIComponent(selectedPath)}`)
      .then(async (res) => {
        if (!res.ok) throw new Error('Unable to read selected file.');
        return res.json() as Promise<{ path: string; size: number; lines: number; content: string }>;
      })
      .then((data) => {
        if (!active) return;
        setFileContent(data.content);
        setFileMeta({ lines: data.lines, size: data.size });
      })
      .catch(() => {
        if (!active) return;
        setFileContent('// Unable to load this file.');
        setFileMeta(null);
      })
      .finally(() => {
        if (active) setLoadingFile(false);
      });
    return () => {
      active = false;
    };
  }, [selectedPath]);

  const categories = useMemo(() => {
    if (!payload) return ['All'];
    return ['All', ...Array.from(new Set(payload.files.map((f) => f.category))).sort()];
  }, [payload]);

  const filteredFiles = useMemo<AndroidFileEntry[]>(() => {
    if (!payload) return [];
    const q = search.trim().toLowerCase();
    return payload.files.filter((file) => {
      const catMatch = selectedCategory === 'All' || file.category === selectedCategory;
      const queryMatch = !q || file.path.toLowerCase().includes(q) || file.category.toLowerCase().includes(q);
      return catMatch && queryMatch;
    });
  }, [payload, search, selectedCategory]);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(fileContent);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  };

  if (loadingList) {
    return (
      <div className="mx-auto max-w-6xl px-6 py-12 text-sm text-slate-500 dark:text-slate-400">
        Loading Android project source tree...
      </div>
    );
  }

  if (listError || !payload) {
    return (
      <div className="mx-auto max-w-6xl px-6 py-12">
        <p className="text-sm text-red-600 dark:text-red-400">{listError ?? 'Source files unavailable.'}</p>
      </div>
    );
  }

  const lines = fileContent.split(/\r?\n/);

  return (
    <section className="mx-auto max-w-7xl px-4 sm:px-6 py-8">
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4 pb-6 border-b border-slate-200 dark:border-slate-800">
        <div>
          <h1 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
            Android Source Explorer
          </h1>
          <p className="mt-1.5 text-sm text-slate-600 dark:text-slate-400 tabular-nums">
            {payload.packageName} · {payload.fileCount} files · {payload.totalLines.toLocaleString()} lines · {formatBytes(payload.totalBytes)}
          </p>
        </div>
        <button
          type="button"
          onClick={onDownloadZip}
          disabled={downloadingZip}
          className="inline-flex items-center justify-center gap-2 px-4 py-2 text-sm font-medium text-white bg-blue-700 hover:bg-blue-800 disabled:opacity-60 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
        >
          <Download className="w-4 h-4" />
          <span>{downloadingZip ? 'Preparing ZIP...' : 'Download Android Project'}</span>
        </button>
      </div>

      <div className="mt-6 grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <aside className="lg:col-span-4 border border-slate-200 dark:border-slate-800 rounded-xl bg-white dark:bg-slate-900 overflow-hidden">
          <div className="p-3 border-b border-slate-200 dark:border-slate-800 space-y-3">
            <div className="relative">
              <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Filter files by name or module..."
                className="w-full pl-9 pr-3 py-2 text-sm rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-blue-600"
              />
            </div>
            <div className="flex flex-wrap gap-1.5">
              {categories.map((cat) => (
                <button
                  key={cat}
                  type="button"
                  onClick={() => setSelectedCategory(cat)}
                  className={`px-2.5 py-1 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                    selectedCategory === cat
                      ? 'bg-blue-700 text-white'
                      : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700'
                  }`}
                >
                  {cat}
                </button>
              ))}
            </div>
          </div>

          <div className="max-h-[600px] overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800">
            {filteredFiles.length === 0 ? (
              <p className="p-4 text-sm text-slate-500 dark:text-slate-400">No files match that filter.</p>
            ) : (
              filteredFiles.map((file) => {
                const isSelected = file.path === selectedPath;
                const fileName = file.path.split('/').pop() ?? file.path;
                const dirPath = file.path.includes('/')
                  ? file.path.slice(0, file.path.lastIndexOf('/'))
                  : '';
                return (
                  <button
                    key={file.path}
                    type="button"
                    onClick={() => setSelectedPath(file.path)}
                    className={`w-full text-left px-3.5 py-2.5 transition-colors cursor-pointer ${
                      isSelected
                        ? 'bg-blue-50 dark:bg-blue-950/50 text-blue-900 dark:text-blue-200'
                        : 'hover:bg-slate-50 dark:hover:bg-slate-800/60 text-slate-800 dark:text-slate-200'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-sm font-medium truncate flex items-center gap-2">
                        <FileCode2 className="w-3.5 h-3.5 shrink-0 opacity-65" />
                        <span className="truncate">{fileName}</span>
                      </span>
                      <span className="text-xs text-slate-500 dark:text-slate-400 tabular-nums shrink-0">
                        {file.lines}L
                      </span>
                    </div>
                    {dirPath && (
                      <div className="mt-0.5 text-xs text-slate-500 dark:text-slate-400 font-mono truncate pl-5">
                        {dirPath}
                      </div>
                    )}
                  </button>
                );
              })
            )}
          </div>
        </aside>

        <div className="lg:col-span-8 border border-slate-200 dark:border-slate-800 rounded-xl bg-white dark:bg-slate-900 overflow-hidden">
          <div className="flex items-center justify-between gap-3 px-4 py-3 border-b border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-950/60">
            <div className="min-w-0">
              <div className="text-sm font-mono font-medium text-slate-900 dark:text-slate-100 truncate">
                {selectedPath || 'Select a file'}
              </div>
              {fileMeta && (
                <div className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                  {fileMeta.lines} lines · {formatBytes(fileMeta.size)}
                </div>
              )}
            </div>
            <button
              type="button"
              onClick={handleCopy}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-md border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
            >
              {copied ? <Check className="w-3.5 h-3.5 text-blue-600" /> : <Copy className="w-3.5 h-3.5" />}
              <span>{copied ? 'Copied' : 'Copy'}</span>
            </button>
          </div>

          <div className="max-h-[620px] overflow-auto bg-slate-950 text-slate-100">
            {loadingFile ? (
              <p className="p-6 text-sm text-slate-400">Loading source file...</p>
            ) : (
              <table className="w-full text-xs font-mono leading-relaxed border-collapse">
                <tbody>
                  {lines.map((line, index) => (
                    <tr key={index} className="hover:bg-slate-900/70">
                      <td className="select-none text-right pr-4 pl-4 py-0.5 text-slate-500 tabular-nums align-top w-12">
                        {index + 1}
                      </td>
                      <td className="pr-4 py-0.5 whitespace-pre text-slate-100">{line || ' '}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        </div>
      </div>
    </section>
  );
}
