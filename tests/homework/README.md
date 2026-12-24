# Local-only assignment access-rule test

Run in a disposable npm environment (not connected to the production Firebase project):

```sh
npm install --no-save firebase@11.10.0 @firebase/rules-unit-testing@4.0.1 firebase-tools@14.8.0
npx firebase emulators:exec --only firestore --project demo-teacher-homework 'node tests/homework/firestore.test.cjs'
```

The rules emulator checks recipient/teacher access, constrained listing, rejection of unauthorized and unverified users, immutable submissions and feedback. The app uses a built-in bank: hiding answer buttons during an assignment is not tamper-proof exam proctoring. Teachers should review written arguments themselves. Google login and a correctly deployed Firestore configuration are required for cloud assignments; v1 offline links and local practice do not require an account.
