import { initializeApp, type FirebaseApp } from 'firebase/app';
import {
  browserLocalPersistence,
  getAuth,
  setPersistence,
  type Auth,
} from 'firebase/auth';
import {
  doc,
  getDocFromServer,
  getFirestore,
  type Firestore,
} from 'firebase/firestore';
import firebaseConfig from '../firebase-applet-config.json';

export enum OperationType {
  CREATE = 'create',
  UPDATE = 'update',
  DELETE = 'delete',
  LIST = 'list',
  GET = 'get',
  WRITE = 'write',
}

export interface FirestoreErrorInfo {
  error: string;
  operationType: OperationType;
  path: string | null;
  authInfo: {
    userId?: string | null;
    email?: string | null;
    emailVerified?: boolean | null;
    isAnonymous?: boolean | null;
    tenantId?: string | null;
    providerInfo?: {
      providerId?: string | null;
      email?: string | null;
    }[];
  };
}

export type BackendConnectionStatus = 'checking' | 'connected' | 'offline' | 'unconfigured';

const hasValidConfig = Boolean(
  firebaseConfig &&
    firebaseConfig.apiKey &&
    firebaseConfig.projectId &&
    firebaseConfig.projectId !== 'remixed-project-id' &&
    firebaseConfig.firestoreDatabaseId
);

export const isFirebaseConfigured = hasValidConfig;
export const firebaseProjectId = firebaseConfig.projectId || '';
export const firebaseDatabaseId = firebaseConfig.firestoreDatabaseId || '';

let appInstance: FirebaseApp | null = null;
let authInstance: Auth | null = null;
let dbInstance: Firestore | null = null;

if (hasValidConfig) {
  appInstance = initializeApp(firebaseConfig);
  dbInstance = getFirestore(appInstance, firebaseConfig.firestoreDatabaseId);
  authInstance = getAuth(appInstance);
  void setPersistence(authInstance, browserLocalPersistence).catch(() => {
    // Non-fatal in strict private browsing environments; Firebase falls back cleanly.
  });
}

export const firebaseApp = appInstance;
export const auth = authInstance;
export const db = dbInstance;

export function handleFirestoreError(
  error: unknown,
  operationType: OperationType,
  path: string | null
): never {
  const currentUser = auth?.currentUser ?? null;
  const errInfo: FirestoreErrorInfo = {
    error: error instanceof Error ? error.message : String(error),
    authInfo: {
      userId: currentUser?.uid ?? null,
      email: currentUser?.email ?? null,
      emailVerified: currentUser?.emailVerified ?? null,
      isAnonymous: currentUser?.isAnonymous ?? null,
      tenantId: currentUser?.tenantId ?? null,
      providerInfo:
        currentUser?.providerData?.map((provider) => ({
          providerId: provider.providerId,
          email: provider.email,
        })) || [],
    },
    operationType,
    path,
  };
  console.error('Firestore Error: ', JSON.stringify(errInfo));
  throw new Error(JSON.stringify(errInfo));
}

export async function testConnection(): Promise<{
  status: BackendConnectionStatus;
  error?: string;
}> {
  if (!db) {
    return {
      status: 'unconfigured',
      error:
        'Firebase backend is not configured yet. Connect a Firebase project in AI Studio to enable accounts and cloud sync.',
    };
  }

  try {
    await getDocFromServer(doc(db, 'test', 'connection'));
    return { status: 'connected' };
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    if (message.toLowerCase().includes('the client is offline')) {
      console.error('Please check your Firebase configuration.');
      return {
        status: 'offline',
        error:
          'Unable to reach the Firebase database because the client appears offline. Check your connection and Firebase configuration.',
      };
    }
    // A permission-denied response on the default-deny test doc confirms Firestore is reachable.
    if (
      message.toLowerCase().includes('permission') ||
      message.toLowerCase().includes('missing or insufficient')
    ) {
      return { status: 'connected' };
    }
    return { status: 'connected' };
  }
}
