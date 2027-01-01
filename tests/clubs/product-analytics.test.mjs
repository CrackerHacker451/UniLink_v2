import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails } from '@firebase/rules-unit-testing';
import { collection, doc, getDoc, getDocs, setDoc, updateDoc, deleteDoc } from 'firebase/firestore';

let env;
before(async () => {
  env = await initializeTestEnvironment({projectId:'demo-unilink-clubs',firestore:{
    rules:readFileSync(new URL('../../firestore.rules', import.meta.url),'utf8')
  }});
});
after(async () => { await env?.cleanup(); });
test('analytics collections cannot be read or forged by clients including enrolled admin accounts', async () => {
  const paths = ['productAnalyticsConfig/collection','productAnalyticsConsent/student',
    'productAnalyticsDedup/private','productAnalyticsDaily/2027-01-01','productAnalyticsWeekly/2026-12-28'];
  // Use unique records only, no global clear that could interfere with other test files.
  await env.withSecurityRulesDisabled(async ctx => {
    const db = ctx.firestore();
    for (const path of paths) await setDoc(doc(db,path),{test:true});
  });
  const student = env.authenticatedContext('student',{email:'student@example.edu',nstEmail:'student@example.edu',email_verified:true}).firestore();
  const admin = env.authenticatedContext('admin',{email:'admin@nl-lobby.app',nstEmail:'admin@nl-lobby.app',email_verified:true,analyticsViewer:true}).firestore();
  const anonymous = env.unauthenticatedContext().firestore();
  for (const db of [student,admin,anonymous]) {
    for (const path of paths) {
      await assertFails(getDoc(doc(db,path)));
      await assertFails(getDocs(collection(db,path.split('/')[0])));
      await assertFails(setDoc(doc(db,path),{enabled:true,adultEligible:true,optedIn:true}));
      await assertFails(updateDoc(doc(db,path),{test:false}));
      await assertFails(deleteDoc(doc(db,path)));
    }
  }
});
