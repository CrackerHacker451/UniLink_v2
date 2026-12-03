import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { arrayRemove, arrayUnion, doc, getDoc, serverTimestamp, setDoc, updateDoc } from 'firebase/firestore';

let env;
const account = (uid, claims = { email_verified: true }) => env.authenticatedContext(uid, {
  name: uid, ...claims
}).firestore();
const project = (db, id) => doc(db, 'projects', id);
const details = (id, uid, source) => ({
  projectId: id,
  title: 'Campus study group',
  description: 'Build a shared study plan.',
  ownerId: uid,
  ownerName: uid,
  skillsRequired: ['Study planning'],
  tags: [],
  members: [uid],
  maxTeamSize: 2,
  status: 'Open',
  progress: 0,
  chatGroupId: id,
  source,
  createdAt: serverTimestamp()
});

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-unilink-shared-projects',
    firestore: { rules: readFileSync(new URL('../../firestore.rules', import.meta.url), 'utf8') }
  });
  await env.clearFirestore();
});
after(async () => { await env?.cleanup(); });

test('both clients write the app project schema through the same authorization rule', async () => {
  const web = account('web-owner');
  const android = account('app-owner', { humanVerified: true });
  await assertSucceeds(setDoc(project(web, 'web-project'), details('web-project', 'web-owner', 'newtonslobby')));
  await assertSucceeds(setDoc(project(android, 'app-project'), details('app-project', 'app-owner', 'unilink_app')));
  await assertSucceeds(getDoc(project(android, 'web-project')));
  await assertSucceeds(getDoc(project(web, 'app-project')));
  await assertFails(getDoc(project(account('new-user', {}), 'web-project')));
  await assertFails(setDoc(project(web, 'forged'), details('forged', 'app-owner', 'newtonslobby')));
  await assertFails(setDoc(project(web, 'owner-spoof'), {
    ...details('owner-spoof', 'web-owner', 'newtonslobby'),
    ownerName: 'app-owner'
  }));
});

test('only the joining user can claim a spot and a completed team rejects new members', async () => {
  const owner = account('owner');
  const member = account('member');
  const outsider = account('outsider');
  const id = 'two-spots';
  await assertSucceeds(setDoc(project(owner, id), details(id, 'owner', 'unilink_app')));
  await assertFails(updateDoc(project(outsider, id), { members: arrayUnion('member') }));
  await assertSucceeds(updateDoc(project(member, id), { members: arrayUnion('member') }));
  await assertFails(updateDoc(project(outsider, id), { members: arrayUnion('outsider') }));
  await assertFails(updateDoc(project(member, id), { ownerId: 'member' }));
  await assertFails(updateDoc(project(owner, id), { members: arrayRemove('owner') }));
  await assertSucceeds(updateDoc(project(member, id), { members: arrayRemove('member') }));
  await assertFails(updateDoc(project(outsider, id), { status: 'Completed', progress: 100 }));
  await assertSucceeds(updateDoc(project(owner, id), { status: 'Completed', progress: 100 }));
  await assertFails(updateDoc(project(outsider, id), { members: arrayUnion('outsider') }));
});
