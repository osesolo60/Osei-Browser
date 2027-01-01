import { useState } from 'react';
import { Check, Copy, Download } from 'lucide-react';

interface BuildGuideViewProps {
  onDownloadZip: () => void;
  downloadingZip: boolean;
}

const COMMAND_BLOCKS = [
  {
    title: '01. Run unit tests (included Gradle 8.14.9 wrapper)',
    command: './gradlew testDebugUnitTest',
  },
  {
    title: '02. Run Android Lint checks',
    command: './gradlew lintDebug',
  },
  {
    title: '03. Run instrumented Room database tests (requires emulator or device)',
    command: './gradlew connectedDebugAndroidTest',
  },
  {
    title: '04. Build debug APK',
    command: './gradlew assembleDebug',
  },
  {
    title: '05. Create release upload keystore (store safely outside Git)',
    command:
      'keytool -genkey -v -keystore osei-upload.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload',
  },
  {
    title: '06. Build signed Android App Bundle (.aab) for Google Play',
    command: `export OSEI_KEYSTORE_PATH="/path/to/osei-upload.jks"
export OSEI_KEYSTORE_PASSWORD="your-store-password"
export OSEI_KEY_ALIAS="upload"
export OSEI_KEY_PASSWORD="your-key-password"
./gradlew bundleRelease`,
  },
];

const PLAY_STORE_STEPS = [
  'Enrol the app in Play App Signing inside Google Play Console before your first upload.',
  'Application ID and namespace are standardized to lowercase com.osei.browser across Gradle, manifest, Kotlin sources, and tests.',
  'Publish a privacy policy URL accurately stating local-only Room storage, optional camera/mic/location prompts, and WebView behavior.',
  'Complete the Data Safety form and verify android:allowBackup="false" and usesCleartextTraffic="false" remain enabled in release builds.',
  'Prepare phone, 7-inch tablet, and 10-inch tablet screenshots alongside a 512x512 launcher icon and 1024x500 feature graphic.',
  'Ship to the Internal Testing track first and verify real WebView downloads, file uploads, SSL error blocking, and dark/light theming on physical devices.',
];

export function BuildGuideView({ onDownloadZip, downloadingZip }: BuildGuideViewProps) {
  const [copiedIndex, setCopiedIndex] = useState<number | null>(null);

  const copyCommand = async (text: string, index: number) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedIndex(index);
      setTimeout(() => setCopiedIndex(null), 1600);
    } catch {
      setCopiedIndex(null);
    }
  };

  return (
    <section className="mx-auto max-w-5xl px-4 sm:px-6 py-8 space-y-10">
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4 pb-6 border-b border-slate-200 dark:border-slate-800">
        <div>
          <h1 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900 dark:text-slate-100">
            APK Build & Play Store Guide
          </h1>
          <p className="mt-1.5 text-sm text-slate-600 dark:text-slate-400">
            Target SDK 36 · Minimum SDK 24 · AGP 8.13.2 · Kotlin 2.3.21 · Compose BOM 2026.06.01 · Room 2.8.5
          </p>
        </div>
        <button
          type="button"
          onClick={onDownloadZip}
          disabled={downloadingZip}
          className="inline-flex items-center justify-center gap-2 px-4 py-2 text-sm font-medium text-white bg-blue-700 hover:bg-blue-800 disabled:opacity-60 rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer"
        >
          <Download className="w-4 h-4" />
          <span>{downloadingZip ? 'Preparing ZIP...' : 'Download Project ZIP'}</span>
        </button>
      </div>

      <div className="rounded-xl border border-amber-300/80 dark:border-amber-800/80 bg-amber-50/70 dark:bg-amber-950/30 p-5">
        <h2 className="text-sm font-semibold text-amber-950 dark:text-amber-200">
          Build Verification Status
        </h2>
        <p className="mt-1.5 text-sm text-amber-900 dark:text-amber-100/90 leading-relaxed">
          This web workspace runs on Node.js without Java, Gradle, or the Android SDK. No Android APK compilation, Android Lint, or Gradle test execution was performed here. The bundled archive includes the Gradle 8.14.9 wrapper configuration (<span className="font-mono">gradlew</span>, <span className="font-mono">gradlew.bat</span>, <span className="font-mono">gradle-wrapper.jar</span>, <span className="font-mono">gradle-wrapper.properties</span>) and a GitHub Actions workflow (<span className="font-mono">.github/workflows/android-ci.yml</span>, JDK 21) to run unit tests, Android Lint, debug APK, and release App Bundle builds automatically.
        </p>
      </div>

      <div className="space-y-4">
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
          Gradle Build & Test Commands
        </h2>
        <div className="space-y-4">
          {COMMAND_BLOCKS.map((block, index) => (
            <div
              key={block.title}
              className="rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 overflow-hidden"
            >
              <div className="flex items-center justify-between gap-3 px-4 py-2.5 border-b border-slate-200 dark:border-slate-800">
                <span className="text-sm font-medium text-slate-800 dark:text-slate-200">{block.title}</span>
                <button
                  type="button"
                  onClick={() => copyCommand(block.command, index)}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs font-medium rounded-md border border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 whitespace-nowrap shrink-0 cursor-pointer"
                >
                  {copiedIndex === index ? (
                    <Check className="w-3.5 h-3.5 text-blue-600" />
                  ) : (
                    <Copy className="w-3.5 h-3.5" />
                  )}
                  <span>{copiedIndex === index ? 'Copied' : 'Copy'}</span>
                </button>
              </div>
              <pre className="p-4 text-xs sm:text-sm font-mono bg-slate-950 text-slate-100 overflow-x-auto leading-relaxed">
                <code>{block.command}</code>
              </pre>
            </div>
          ))}
        </div>
      </div>

      <div className="space-y-4">
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
          Google Play Store Publication Checklist
        </h2>
        <ol className="divide-y divide-slate-200 dark:divide-slate-800 border-t border-b border-slate-200 dark:border-slate-800">
          {PLAY_STORE_STEPS.map((step, i) => (
            <li key={step} className="py-3.5 flex gap-4 text-sm text-slate-700 dark:text-slate-300 leading-relaxed">
              <span className="font-mono text-xs text-slate-500 dark:text-slate-400 tabular-nums pt-0.5 shrink-0">
                0{i + 1}.
              </span>
              <span>{step}</span>
            </li>
          ))}
        </ol>
      </div>
    </section>
  );
}
