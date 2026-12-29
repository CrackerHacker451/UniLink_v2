import { after, before, beforeEach, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { getAggregateFromServer, getCountFromServer, sum, writeBatch, limit, startAfter, orderBy, collection, collectionGroup, doc, getDoc, getDocs, query, where, setDoc, updateDoc, serverTimestamp, Timestamp } from 'firebase/firestore';

let env;
const clubPath = 'clubs/test-club';
const db = (uid, claims = {}) => env.authenticatedContext(uid, {email:uid+'@example.edu',email_verified:true, ...claims, nstEmail:(claims).email || uid+'@example.edu'}).firestore();
const stamp = uid => ({ updatedBy: uid, updatedAt: serverTimestamp() });
const club = (uid = 'owner') => ({ name: 'Robotics Club', description: 'Build robots together', category: 'Technology', campus: 'Test campus',
  ownerUid: uid, status: 'pending', joinPolicy: 'approval', reviewNote: '', createdAt: serverTimestamp(), ...stamp(uid) });
const member = (uid, status = 'pending', role = 'member') => ({ uid, status, role, displayName: uid,
  createdAt: serverTimestamp(), ...stamp(uid) });
const admin = () => db('platform', { email: 'admin@nl-lobby.app', email_verified: true });
const memberPath = uid => clubPath + '/clubMembers/' + uid;
const notice = uid => ({ kind: 'announcement', title: 'Welcome students', body: 'First meeting', venue: '', startsAt: null,
  status: 'published', authorUid: uid, createdAt: serverTimestamp(), ...stamp(uid) });
const change = (uid, path, values) => updateDoc(doc(db(uid), path), { ...values, ...stamp(uid) });
before(async () => { env = await initializeTestEnvironment({ projectId: 'demo-unilink-clubs', firestore: {
  rules: readFileSync(new URL('../../firestore.rules', import.meta.url), 'utf8')
} }); });
after(async () => { await env?.cleanup(); });
beforeEach(async () => { await env.clearFirestore(); });
async function seed(status = 'active', policy = 'approval') {
  await env.withSecurityRulesDisabled(async ctx => {
    const d = ctx.firestore();
    await setDoc(doc(d, clubPath), { ...club(), status, joinPolicy: policy });
    for (const [uid, role, state] of [['manager','admin','active'],['mod','moderator','active'],['student','member','active'],['pending','member','pending'],['banned','member','banned']])
      await setDoc(doc(d, memberPath(uid)), member(uid, state, role));
    await setDoc(doc(d, clubPath + '/posts/n1'), notice('owner'));
  });
}
test('applications must be pending and belong to the creator; only platform admins approve', async () => {
  const owner = db('owner');
  await assertFails(setDoc(doc(owner, clubPath), { ...club(), status: 'active' }));
  await assertFails(setDoc(doc(owner, clubPath), { ...club(), ownerUid: 'other' }));
  await assertSucceeds(setDoc(doc(owner, clubPath), club()));
  await assertFails(change('owner', clubPath, { status: 'active' }));
  await assertFails(getDoc(doc(db('stranger'), clubPath)));
  await assertSucceeds(updateDoc(doc(admin(), clubPath), { status: 'active', reviewNote: 'Approved', ...stamp('platform') }));
  await assertSucceeds(getDocs(query(collection(db('stranger'), 'clubs'), where('status','==','active'))));
  await assertFails(change('owner', clubPath, { ownerUid: 'other' }));
  await assertFails(change('owner', clubPath, { name: 'Impersonated name' }));
  await assertFails(change('owner', clubPath, { status: 'archived', name: 'Impersonated name' }));
});
test('open access does not allow self-created staff records or role escalation', async () => {
  await seed();
  await assertFails(setDoc(doc(db('new'), memberPath('new')), member('new','active')));
  await assertFails(setDoc(doc(db('new'), memberPath('new')), member('new','active','admin')));
  await assertFails(change('student', memberPath('student'), { role: 'admin' }));
  await assertFails(change('manager', memberPath('student'), { role: 'admin' }));
  await assertFails(setDoc(doc(db('manager'), memberPath('new')), {...member('new','active','admin'), ...stamp('manager')}));
  await assertSucceeds(setDoc(doc(db('owner'), memberPath('new')), {...member('new','active','moderator'), ...stamp('owner')}));
  await assertFails(change('manager', memberPath('new'), { status:'banned', role:'member' }));
  await assertSucceeds(change('owner', memberPath('banned'), { status: 'active' }));
});
test('access records are private and managers may block non-staff users', async () => {
  await seed();
  await assertSucceeds(getDoc(doc(db('student'), memberPath('student'))));
  await assertFails(getDocs(collection(db('student'), clubPath + '/clubMembers')));
  await assertSucceeds(getDocs(collection(db('owner'), clubPath + '/clubMembers')));
  await assertSucceeds(setDoc(doc(db('manager'), memberPath('new')), {...member('new','banned'), ...stamp('manager')}));
  await assertFails(getDoc(doc(db('new'), clubPath + '/posts/n1')));
  await assertFails(change('new', memberPath('new'), {status:'active'}));
  await assertSucceeds(change('owner', memberPath('new'), {status:'active'}));
  await assertSucceeds(getDoc(doc(db('new'), clubPath + '/posts/n1')));
});
test('announcements, discussion and event registration are open to signed-in users', async () => {
  await seed();
  const path = clubPath + '/posts/n1';
  await assertSucceeds(getDoc(doc(db('student'), path)));
  for (const uid of ['stranger','pending']) await assertSucceeds(getDoc(doc(db(uid), path)));
  await assertFails(getDoc(doc(db('banned'), path)));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), path)));
  await assertFails(setDoc(doc(db('student'), clubPath + '/posts/x'), notice('student')));
  await assertSucceeds(setDoc(doc(db('mod'), clubPath + '/posts/x'), notice('mod')));
  await assertFails(change('mod', path, { body: 'tampered' }));
  const discussion = clubPath + '/discussion/m1';
  const msg = uid => ({ authorUid: uid, displayName: uid, body: 'Hello!', hidden: false, createdAt: serverTimestamp(), ...stamp(uid) });
  await assertFails(setDoc(doc(db('banned'), discussion), msg('banned')));
  await assertSucceeds(setDoc(doc(db('student'), discussion), msg('student')));
  await assertFails(change('student', discussion, { hidden: true, body: '' }));
  await assertSucceeds(change('mod', discussion, { hidden: true, body: '' }));
  const event = clubPath + '/posts/event';
  await assertSucceeds(setDoc(doc(db('owner'), event), { ...notice('owner'), kind: 'event', venue: 'Lab', startsAt: Timestamp.fromMillis(Date.now()+3600000) }));
  const rsvp = uid => ({ uid, displayName: uid, createdAt: serverTimestamp() });
  await assertSucceeds(setDoc(doc(db('student'), event + '/rsvps/student'), rsvp('student')));
  await assertSucceeds(setDoc(doc(db('pending'), event + '/rsvps/pending'), rsvp('pending')));
  await assertFails(setDoc(doc(db('banned'), event + '/rsvps/banned'), rsvp('banned')));
  await assertFails(setDoc(doc(db('student'), event + '/rsvps/pending'), rsvp('pending')));
  await assertFails(getDocs(collection(db('student'),event + '/rsvps')));
  await assertSucceeds(getDocs(collection(db('mod'),event + '/rsvps')));
});
test('suspension freezes member access and writes; only platform can restore', async () => {
  await seed();
  await assertSucceeds(updateDoc(doc(admin(),clubPath), { status:'suspended',reviewNote:'Review required',...stamp('platform') }));
  await assertFails(getDoc(doc(db('student'),clubPath+'/posts/n1')));
  await assertFails(setDoc(doc(db('owner'),clubPath+'/posts/x'),notice('owner')));
  await assertFails(change('owner',clubPath,{status:'active'}));
  await assertSucceeds(updateDoc(doc(admin(),clubPath),{status:'active',reviewNote:'Restored',...stamp('platform')}));
});
test('reports are private and only platform can resolve', async () => {
  await seed();
  const path = 'clubReports/r1';
  await assertSucceeds(setDoc(doc(db('student'),path),{clubId:'test-club',reporterUid:'student',reason:'Moderation concern',status:'open',createdAt:serverTimestamp(),...stamp('student')}));
  await assertFails(getDoc(doc(db('owner'),path)));
  await assertSucceeds(getDoc(doc(db('student'),path)));
  await assertFails(change('student',path,{status:'resolved'}));
  await assertSucceeds(updateDoc(doc(admin(),path),{status:'resolved',...stamp('platform')}));
});

test('club roles are scoped to their own club and cannot moderate another club', async () => {
  await seed();
  const other = 'clubs/other-club';
  await env.withSecurityRulesDisabled(async ctx => {
    const d = ctx.firestore();
    await setDoc(doc(d, other), { ...club('other-owner'), status: 'active' });
    await setDoc(doc(d, other + '/clubMembers/other-member'), member('other-member','active'));
    await setDoc(doc(d, other + '/posts/n1'), notice('other-owner'));
  });
  await assertFails(change('manager', other, { description: 'Unauthorized club changes' }));
  await assertFails(change('manager', other + '/clubMembers/other-member', { status: 'banned' }));
  await assertSucceeds(getDoc(doc(db('mod'), other + '/posts/n1')));
  await assertFails(setDoc(doc(db('mod'), other + '/posts/x'), notice('mod')));
  await assertSucceeds(setDoc(doc(db('other-owner'), other + '/posts/x'), notice('other-owner')));
});
test('relinquishing staff role retains ordinary open access', async () => {
  await seed();
  await assertFails(change('mod', memberPath('mod'), { status: 'left' }));
  await assertSucceeds(change('mod', memberPath('mod'), { status:'left', role:'member' }));
  await assertSucceeds(getDoc(doc(db('mod'), clubPath + '/posts/n1')));
  await assertFails(change('mod', memberPath('mod'), { status:'active', role:'moderator' }));
  await assertFails(setDoc(doc(db('mod'), clubPath + '/posts/x'), notice('mod')));
});
test('resource links are staff-published, open to signed-in users and HTTPS', async () => {
  await seed();
  const path = clubPath + '/resources/r1';
  const resource = uid => ({ title:'Workshop slides',description:'Reference notes',url:'https://example.org/slides',authorUid:uid,status:'published',createdAt:serverTimestamp(),...stamp(uid) });
  await assertFails(setDoc(doc(db('student'),path),resource('student')));
  await assertFails(setDoc(doc(db('mod'),path),{...resource('mod'),url:'javascript:alert(1)'}));
  await assertSucceeds(setDoc(doc(db('mod'),path),resource('mod')));
  await assertSucceeds(getDoc(doc(db('student'),path)));
  await assertSucceeds(getDoc(doc(db('pending'),path)));
  await assertFails(getDoc(doc(db('banned'),path)));
  await assertFails(change('student',path,{status:'archived'}));
  await assertSucceeds(change('manager',path,{status:'archived'}));
});
test('staff-only attendance requires a started event and an existing RSVP', async () => {
  await seed();
  const event = clubPath + '/posts/attendance-event';
  await env.withSecurityRulesDisabled(async ctx => {
    const d = ctx.firestore();
    await setDoc(doc(d,event),{...notice('owner'),kind:'event',venue:'Lab',startsAt:Timestamp.fromMillis(Date.now()-3600000)});
    await setDoc(doc(d,event+'/rsvps/student'),{uid:'student',displayName:'student',createdAt:serverTimestamp()});
  });
  const mark = (actor,uid) => setDoc(doc(db(actor),event+'/attendance/'+uid),{uid,status:'present',...stamp(actor)});
  await assertFails(mark('student','student'));
  await assertFails(mark('mod','pending'));
  await assertSucceeds(mark('mod','student'));
  await assertSucceeds(getDoc(doc(db('student'),event+'/attendance/student')));
  await assertFails(getDoc(doc(db('pending'),event+'/attendance/student')));
  await assertSucceeds(change('owner',event+'/attendance/student',{status:'absent'}));
  await assertFails(change('owner',event,{startsAt:Timestamp.fromMillis(Date.now()+3600000)}));
});

test('club ledger is manager-only, integer-valued and append-only except voiding', async () => {
  await seed();
  const path = clubPath + '/ledger/l1';
  const entry = uid => ({kind:'expense',title:'Workshop supplies',paise:12500,note:'Receipt',authorUid:uid,createdAt:serverTimestamp(),voided:false,...stamp(uid)});
  await assertFails(setDoc(doc(db('student'),path),entry('student')));
  await assertFails(setDoc(doc(db('mod'),path),entry('mod')));
  await assertFails(setDoc(doc(db('manager'),path),{...entry('manager'),paise:-1}));
  await assertSucceeds(setDoc(doc(db('manager'),path),entry('manager')));
  await assertFails(getDoc(doc(db('student'),path)));
  await assertSucceeds(getDoc(doc(db('owner'),path)));
  await assertFails(change('manager',path,{paise:1}));
  await assertSucceeds(change('owner',path,{voided:true}));
  await assertFails(change('owner',path,{voided:false}));
});

test('admin audit records are append-only and attributed to the authenticated admin', async () => {
  await seed();
  const path = 'admin_audit_logs/a1';
  const log = uid => ({logId:'a1',adminUid:uid,adminName:'Admin',actionType:'TEST',targetId:'SYSTEM',details:'Test action',timestamp:serverTimestamp()});
  await assertFails(setDoc(doc(db('student'),path), log('student')));
  await assertFails(setDoc(doc(admin(),path), log('other')));
  await assertSucceeds(setDoc(doc(admin(),path), log('platform')));
  await assertFails(updateDoc(doc(admin(),path), {details:'changed'}));
  await assertFails(getDoc(doc(db('student'),path)));
  await assertSucceeds(getDoc(doc(admin(),path)));
});

test('club pages preserve tied timestamps, role filters and totals beyond the first 200 entries', async () => {
  const { default: assert } = await import('node:assert/strict');
  await seed();
  await env.withSecurityRulesDisabled(async ctx => {
    const d = ctx.firestore();
    for (let start = 0; start < 211; start += 70) {
      const batch = writeBatch(d);
      for (let i = start; i < Math.min(start + 70, 211); ++i) {
        const uid = 'peer' + i;
        batch.set(doc(d, memberPath(uid)), member(uid, 'active', 'moderator'));
        batch.set(doc(d, clubPath + '/posts/' + uid), notice('owner'));
        batch.set(doc(d, clubPath + '/ledger/' + uid), {
          createdAt: serverTimestamp(), kind: i % 2 ? 'income' : 'expense',
          paise: 100, voided: i === 210
        });
      }
      await batch.commit();
    }
  });
  const d = db('owner');
  const records = collection(d, clubPath + '/clubMembers');
  const staff = query(records, where('status', '==', 'active'), where('role', 'in', ['admin', 'moderator']));
  const ledger = collection(d, clubPath + '/ledger');
  const notices = query(collection(d, clubPath + '/posts'), where('kind', '==', 'announcement'), orderBy('createdAt', 'desc'));
  for (const [source, count] of [[staff, 213], [notices, 212], [query(ledger, orderBy('createdAt', 'desc')), 211]]) {
    assert.equal((await getCountFromServer(source)).data().count, count);
    const seen = new Set();
    let cursor;
    do {
      const page = await getDocs(query(source, ...(cursor ? [startAfter(cursor)] : []), limit(31)));
      for (const row of page.docs.slice(0, 30)) {
        assert.ok(!seen.has(row.id));
        seen.add(row.id);
      }
      cursor = page.size === 31 ? page.docs[29] : null;
    } while (cursor);
    assert.equal(seen.size, count);
  }
  for (const kind of ['income', 'expense']) {
    const valid = query(ledger, where('voided', '==', false), where('kind', '==', kind));
    assert.equal((await getAggregateFromServer(valid, { amount: sum('paise') })).data().amount, 10500);
  }
  await assertFails(getCountFromServer(collection(db('student'), clubPath + '/ledger')));
});
