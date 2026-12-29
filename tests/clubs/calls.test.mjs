import {before,after,test} from 'node:test';
import {readFileSync} from 'node:fs';
import {initializeTestEnvironment,assertSucceeds,assertFails} from '@firebase/rules-unit-testing';
import {doc,setDoc,getDoc,updateDoc,writeBatch,serverTimestamp,deleteDoc} from 'firebase/firestore';
let env;
before(async()=>{
  env=await initializeTestEnvironment({projectId:'demo-unilink-calls',firestore:{
    rules:readFileSync(new URL('../../firestore.rules',import.meta.url),'utf8')}});
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async ctx=>{
    const db=ctx.firestore();
    for(const uid of ['a','b','c']) await setDoc(doc(db,'users',uid),{blockedUsers:uid==='c'?['a']:[]});
  });
});
after(async()=>env?.cleanup());
const user=uid=>env.authenticatedContext(uid,{email:uid+'@example.edu',nstEmail:uid+'@example.edu',email_verified:true}).firestore();
test('both users opt in, pair atomically and can only release their own ticket', async()=>{
  const a=user('a'),b=user('b');
  const entry={state:'waiting',topic:'any',skip:'',ticket:'a'.repeat(36),joinedAt:serverTimestamp()};
  const mine=doc(a,'matchQueue/a'),peer=doc(a,'matchQueue/b');
  await assertFails(setDoc(peer,entry));
  await assertSucceeds(setDoc(mine,entry));
  await assertSucceeds(setDoc(doc(b,'matchQueue/b'),entry));
  const match={state:'paired',callId:'session_'+'f'.repeat(36)};
  await assertFails(updateDoc(peer,{...match,peer:'a'}));
  const batch=writeBatch(a);
  batch.update(mine,{...match,peer:'b'});
  batch.update(peer,{...match,peer:'a'});
  await assertSucceeds(batch.commit());
  await assertFails(deleteDoc(peer));
  await assertSucceeds(deleteDoc(mine));
});
test('only peers see signaling, callee answers once, terminal calls stay closed',async()=>{
  const a=user('a'),b=user('b'),c=user('c');
  const call=db=>doc(db,'calls/test');
  const offer={callerId:'a',calleeId:'b',offer:{type:'offer',description:'sdp'},callerCamera:true,status:'active',createdAt:serverTimestamp()};
  await assertFails(setDoc(call(c),offer));
  await assertFails(setDoc(call(a),{...offer,calleeId:'c'}));
  await assertSucceeds(setDoc(call(a),offer));
  await assertFails(getDoc(call(c)));
  const answer={answer:{type:'answer',description:'reply'},calleeCamera:true};
  await assertFails(updateDoc(call(a),answer));
  await assertSucceeds(updateDoc(call(b),answer));
  await assertFails(updateDoc(call(b),{answer:{type:'answer',description:'other'}}));
  const ice={senderId:'a',candidate:'ice',sdpMLineIndex:0,sdpMid:'0'};
  await assertFails(setDoc(doc(call(b),'candidates/i'),ice));
  await assertSucceeds(setDoc(doc(call(a),'candidates/i'),ice));
  await assertFails(getDoc(doc(call(c),'candidates/i')));
  await assertSucceeds(updateDoc(call(b),{status:'ended',endedAt:serverTimestamp()}));
  await assertFails(updateDoc(call(a),{status:'active'}));
});
