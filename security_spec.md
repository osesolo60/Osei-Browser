# Osei Browser Account System — Security Specification

## 1. Data Invariants
1. **Strict Ownership Isolation**: Every document lives beneath `/users/{userId}/...`, where `{userId}` matches `request.auth.uid` and the document's `uid` or `ownerId` field matches `request.auth.uid`.
2. **No Plain-Text Passwords or Credentials**: Passwords are managed exclusively by Firebase Authentication. No Firestore schema allows `password`, `passwordHash`, `salt`, or `role` shadow fields.
3. **PII Isolation**: User email addresses and display names reside strictly in `/users/{userId}/private/profile` with zero cross-user read or list access.
4. **Email Verification Gate for Synced Data**: Synced bookmarks, browsing history, and browser preferences require `request.auth.token.email_verified == true`.
5. **Immutable Identity & Creation Timestamps**: `uid`, `ownerId`, and `createdAt` cannot be modified after creation. All `createdAt`, `updatedAt`, and `visitedAt` fields must equal server `request.time`.
6. **Bounded Payloads & Safe URLs**: Every string has explicit min/max lengths, document IDs match `^[a-zA-Z0-9_\-]+$` (max 128 chars), and bookmark/history URLs must start with `http://` or `https://`.
7. **Default Deny**: Any unmatched path (including collection group or root queries) is denied.

## 2. The "Dirty Dozen" Attack Payloads (All Must Return `PERMISSION_DENIED`)
1. **Cross-User Profile Read**: User `B` reads `/users/A/private/profile`.
2. **Cross-User Bookmark List**: User `B` lists `/users/A/bookmarks`.
3. **Identity Spoofing on Profile Create**: User `A` writes `/users/A/private/profile` with `uid: "B"`.
4. **Shadow Field Injection (Privilege Escalation)**: User `A` writes `/users/A/private/profile` with extra field `isAdmin: true` or `password: "secret"`.
5. **Email Verification Bypass (Bookmark Write)**: Unverified user (`email_verified: false`) writes `/users/A/bookmarks/bm1`.
6. **Email Verification Bypass (History Write)**: Unverified user (`email_verified: false`) writes `/users/A/history/h1`.
7. **Unsafe URL Scheme Injection**: Verified user writes bookmark with `url: "javascript:alert(1)"`.
8. **ID Poisoning**: Verified user creates bookmark at `/users/A/bookmarks/` + `'x'.repeat(200)`.
9. **Immutable Timestamp Tampering**: Verified user updates `/users/A/bookmarks/bm1` with a forged past `createdAt`.
10. **Client-Forged Timestamp**: User creates `/users/A/private/profile` with client-supplied `createdAt: "2020-01-01T00:00:00Z"`.
11. **Value Poisoning on Update**: Verified user updates `displayName` to a 500-character string or boolean.
12. **Unauthenticated Write**: Signed-out request attempts to create or update `/users/A/preferences/browser`.
