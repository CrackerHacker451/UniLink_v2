import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { collection, getDocs, limit, orderBy, query, where, writeBatch, deleteDoc, arrayRemove, arrayUnion, doc, getDoc, serverTimestamp, setDoc, updateDoc } from 'firebase/firestore';

let env;
const account = (uid, claims = { email_verified: true }) => env.authenticatedContext(uid, {
  name: uid, email: uid+'@example.edu', email_verified:true, nstEmail: Object.keys(claims).length ? uid+'@example.edu' : '', ...claims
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

test('project messages and web mirrors follow current membership and authenticated authorship', async () => {
  const id = 'project-chat';
  const owner = account('author');
  const member = account('reader', {humanVerified:true});
  const outsider = account('other');
  await assertSucceeds(setDoc(project(owner, id), details(id, 'author', 'unilink_app')));
  await assertSucceeds(updateDoc(project(member, id), {members:arrayUnion('reader')}));
  const paths = ['projects', 'hl_teams'];
  const message = (db, path, key = 'one') => doc(db, path, id, 'messages', key);
  const data = {senderId:'author', text:'hello', messageText:'hello', timestamp:serverTimestamp()};
  const batch = writeBatch(owner);
  for (const path of paths) batch.set(message(owner, path), data);
  await assertSucceeds(batch.commit());
  for (const path of paths) {
    await assertSucceeds(getDoc(message(member, path)));
    await assertFails(getDoc(message(outsider, path)));
    await assertFails(setDoc(message(outsider, path, 'two'), {...data, senderId:'other'}));
    await assertFails(setDoc(message(member, path, 'two'), data));
    await assertFails(updateDoc(message(member, path), {text:'changed'}));
    await assertFails(deleteDoc(message(member, path)));
  }
  await assertSucceeds(updateDoc(project(member, id), {members:arrayRemove('reader')}));
  for (const path of paths) {
    await assertFails(getDoc(message(member, path)));
    await assertFails(setDoc(message(member, path, 'left'), {...data, senderId:'reader'}));
    await assertSucceeds(deleteDoc(message(owner, path)));
  }
});

test('project photos use one message ID across both paths without a download URL', async () => {
  const owner = account('photographer'), id = 'photos';
  await assertSucceeds(setDoc(project(owner,id),details(id,'photographer','unilink_app')));
  const photo = {senderId:'photographer',type:'project_image',text:'Photo',timestamp:serverTimestamp()};
  const key = '12345678-1234-1234-1234-123456789012';
  const batch = writeBatch(owner);
  for (const path of ['projects','hl_teams']) {
    const message = k => doc(owner,path,id,'messages',k);
    await assertFails(setDoc(message('invalid'),photo));
    await assertFails(setDoc(message(key),{...photo,mediaUrl:'https://example.org'}));
    batch.set(message(key),photo);
  }
  await assertSucceeds(batch.commit());
});

test('teams can name an event without publishing an official listing', async () => {
  const db = account('organizer');
  await assertSucceeds(setDoc(project(db, 'event-team'), {
    ...details('event-team','organizer','unilink_app'), hackathonName:'Build Day'
  }));
  await assertFails(setDoc(doc(db,'hackathon_teams','generated'),{title:'AI suggestion'}));
  await assertFails(setDoc(doc(db,'campusEvents','generated'),{title:'Unreviewed',published:true}));
});

test('hackathon feed queries require publication, enrollment and a result limit', async () => {
  const end = new Date('2030-04-02T12:00:00Z');
  await env.withSecurityRulesDisabled(async ctx => {
    const db = ctx.firestore();
    for (const published of [true,false]) {
      await setDoc(doc(db,'campusEvents',String(published)),{category:'Hackathon',published,endsAt:end});
    }
  });
  const events = db => collection(db,'campusEvents');
  const page = (db, size) => getDocs(query(events(db),where('published','==',true),
    where('category','==','Hackathon'),where('endsAt','>',new Date('2030-04-01T12:00:00Z')),
    orderBy('endsAt'),limit(size)));
  const signedIn = account('reader');
  const result = await assertSucceeds(page(signedIn,150));
  if (result.size !== 1 || result.docs[0].id !== 'true') throw Error('expected only published events');
  await assertFails(page(account('no-roster',{}),150));
  await assertFails(page(signedIn,151));
  await assertFails(getDocs(query(events(signedIn),limit(10))));
  await assertFails(getDoc(doc(signedIn,'campusEvents','false')));
});
